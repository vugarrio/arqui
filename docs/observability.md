# Observabilidad — LGTM (Grafana + Loki + Tempo + Prometheus)

> **Estado (2026-08-01): gateway, user-ms, product-ms, order-ms, notification-ms y billing-ms
> instrumentados y verificados E2E — solo falta catalog-ms.** Las 3 señales de cada uno
> llegan a Grafana con correlación traza↔logs. **El criterio de hecho del plan está
> cumplido**: una compra por el gateway produce el waterfall `gateway → order-ms` en Tempo,
> localizable con el `X-Trace-Id` que el edge devuelve al cliente, y desde ahí se salta a
> los logs de Loki de ambos servicios ([plan](plans/2026-07-12-observabilidad-lgtm.md)).
> **Plantillas: gateway/order-ms/notification-ms para Boot 4; user-ms para Boot 3.5.**
>
> **El que falta, y se queda así**: **catalog-ms** es un **micro externo** y **de momento no se
> adapta al estándar de arqui** (decisión 2026-08-11) — no se instrumenta. Asumimos el hueco:
> **cualquier flujo que lo atraviese pierde la correlación en Tempo**, y eso es un límite
> conocido del diagnóstico, no un fallo que investigar cuando aparezca. Estado y coste en
> [D-6](technical-debt.md#d-6--catalog-ms-fuera-de-la-plataforma-común).
>
> Si algún día se reabre, el trabajo se agrupa por una razón técnica: es Boot **4.0.6** (SDK
> OTel 1.55) y el appender alineado a ese SDK no es el 2.28.x de Boot 4.1, así que conviene
> instrumentarlo **al subirlo a 4.1** para no arrastrar un pin como el de product-ms. Esa misma
> versión lo deja fuera del `arqui-security-starter`, de modo que el orden sería: subir a Boot
> 4.1 → adoptar el starter de seguridad → instrumentar.
>
> **billing-ms instrumentado el 2026-08-01** aplicando el patrón de abajo (sustituido el par
> micrometer-tracing por el starter). Verificado en vivo: una compra real produjo una **traza
> distribuida que cruza 4 servicios** — `order-ms` (relay del outbox → `arqui.order.events
> send`) → `notification-ms` y `billing-ms` (ambos `arqui.order.events process`) →
> `user-ms` (`http get /users/{id}`) —, sus logs en Loki con `trace_id`/`span_id`, y en
> Prometheus tanto `http_server_requests_*` como `spring_kafka_listener_*`.

## Qué hay desplegado

UN contenedor en el compose del monorepo (`docker/docker-compose.yml`, servicio `lgtm`):
`grafana/otel-lgtm:0.28.0` con Grafana + Loki (logs) + Tempo (trazas) + Prometheus
(métricas) + OTel Collector precableados. Los micros **empujan** por OTLP (protocolo
vendor-neutral): cambiar de backend mañana es cambiar el contenedor, no tocar micros.

| Qué | URL |
|---|---|
| Grafana (anónimo, sin login) | http://localhost:3000 |
| Métricas (drilldown Prometheus) | http://localhost:3000/a/grafana-metricsdrilldown-app |
| Trazas (drilldown Tempo) | http://localhost:3000/a/grafana-exploretraces-app |
| Logs (drilldown Loki) | http://localhost:3000/a/grafana-lokiexplore-app |
| Explore (consulta libre a los 3) | http://localhost:3000/explore |
| Endpoint OTLP (los micros exportan aquí) | localhost:4318 (HTTP) / :4317 (gRPC) |

El flujo estrella: en una traza de Tempo, el botón **"Logs for this span"** salta a Loki
filtrado por ese `traceId`. `start-all.sh` imprime estas URLs al terminar.

**De una petición a su traza en 2 pasos** (verificado E2E 2026-07-16): toda respuesta del
gateway trae `X-Trace-Id`; pégalo en Tempo y tienes el waterfall completo del salto:

```
http post                          [SERVER ] 122 ms   arqui-gateway     ← raíz (X-Trace-Id)
  ├─ security filterchain / authorize exchange / secured request  [INTERNAL]
  └─ HTTP POST                     [CLIENT ] 116 ms   arqui-gateway     ← llamada proxificada
       └─ http post /api/orders    [SERVER ] 114 ms   arqui-order-ms
            └─ get · pexpire · del [CLIENT ]          arqui-order-ms    ← carrito en Redis
```

En Loki, ese mismo `trace_id` trae el access log del edge (`POST /api/orders 201 122ms`) y los
hitos de negocio del micro — la latencia del access log y la del span raíz cuadran.

## Patrón de instrumentación por micro (Boot 4 — plantilla: notification-ms)

> **Usa notification-ms, no product-ms, como plantilla nueva**: hacen lo mismo, pero
> notification-ms resuelve la versión del appender por alineación (sin pin) y product-ms
> arrastra el pin del piloto. Ambos verificados.
>
> Nota fase 6 (2026-07-20): se implementó un `arqui-observability-starter` que absorbía
> los pasos 1-3 y 5, y se DESCARTÓ por decisión del PO — este patrón por-micro sigue
> siendo el canónico. (De aquel trabajo queda un aviso útil si algún día vuelve: una
> autoconfig con `@ConditionalOnBean(OpenTelemetry.class)` debe ordenarse
> `after = OpenTelemetrySdkAutoConfiguration.class` o el install desaparece en silencio.)

1. **Pom del boot**: `spring-boot-starter-opentelemetry` (sustituye al par
   `spring-boot-micrometer-tracing-opentelemetry` + `micrometer-tracing-bridge-otel`;
   con el starter, ese gotcha de las dos dependencias desaparece) + el appender de logs
   `io.opentelemetry.instrumentation:opentelemetry-logback-appender-1.0` (alpha, asumido).
2. **Versión del appender = la que corresponde al SDK OTel del BOM de Boot**, no la última
   publicada. En Boot 4.1 (SDK 1.62) es **`2.28.1-alpha`** — arrastra `api-incubator
   1.62.0-alpha` y **no hace falta pin**. La `2.29.0-alpha` salta a `1.63` y reintroduce el
   fallo del gotcha 2. Comprueba con `mvn dependency:tree` que SDK y `api-incubator` van a
   la par. (product-ms usa `2.21.0-alpha` + pin de `api-incubator` en el pom padre: llega al
   mismo sitio por la fuerza — es el camino viejo, no lo copies.)
3. **`OtelConfig` en bootstrap**: bean que llama `OpenTelemetryAppender.install(openTelemetry)`
   — sin él los logs se descartan en silencio.
4. **`logback-spring.xml`**: appender `OTEL` con `captureMdcAttributes=*` colgado del
   root, junto al de consola. La consola sigue siendo para humanos (patrón
   `[app,traceId,...]` intacto); a Loki los logs viajan estructurados por OTLP —
   **el JSON en consola no hace falta nunca**.
5. **Toggles por perfil**: exports **OFF en la capa común** de `application.yml` (seguro
   para tests/CI), **ON en `-local`**. Apagar una señal = poner su `enabled` a `false`:
   - métricas: `management.otlp.metrics.export.enabled`
   - trazas: `management.tracing.export.enabled`
   - logs: `management.logging.export.otlp.enabled`
6. **`service.name`** sale solo de `spring.application.name` (default de Boot) — no hace
   falta `resource-attributes`. **Sampling 1.0 en `-local`** (el default 0.1 perdería 9 de
   cada 10 trazas en una demo).
7. **En el gateway (WebFlux), las métricas por ruta NO están donde crees**: sus
   `http_server_requests_*` salen con **`uri=UNKNOWN`** en el tráfico proxificado — WebFlux no
   puede mapear la ruta a un patrón de controller, porque no hay controller. La visibilidad
   por ruta está en la métrica propia de Spring Cloud Gateway, que sí trae `routeId`:
   ```promql
   spring_cloud_gateway_requests_milliseconds_count{job="arqui-gateway", routeId="order"}
   ```
   No hay que activar nada (viene con el starter del gateway). Lo demás es idéntico al resto
   de Boot 4; `spring.reactor.context-propagation: auto` (ya presente) es lo que restaura el
   MDC en los hilos de Reactor — sin eso los logs saldrían sin traceId aunque el tracer vaya.
8. **Si el micro trabaja por Kafka, `observation-enabled` NO es opcional**:
   `spring.kafka.listener.observation-enabled: true` (consumer) y
   `spring.kafka.template.observation-enabled: true` (productor / DLQ). Sin el del listener
   no hay span para el consumo, y como **solo lo emitido dentro de un span lleva traceId**
   (gotcha 4), los hitos de negocio del micro llegan a Loki sin correlación y no hay traza
   del flujo real — instrumentar solo HTTP en un micro dirigido por eventos deja fuera
   justo su trabajo. Ya lo tienen order-ms, product-ms (productor), notification-ms y billing-ms.
   De regalo, da métricas `spring_kafka_listener_*`.

## Cómo propaga Kafka el traceparent (mecanismo, no solo el flag)

Los dos `observation-enabled` del gotcha 8 no son un simple "activa métricas": son lo que
hace que **productor y consumidor terminen en la MISMA traza**, sin una línea de código
propia. Verificado contra las clases reales de `spring-kafka-4.1.0.jar` (la que resuelve
order-ms):

```
PRODUCTOR (kafkaTemplate.send(), con template.observation-enabled)
  1. KafkaTemplate abre una Observation envolviendo un
     KafkaRecordSenderContext(ProducerRecord)
  2. El handler de trazado (registrado global por micrometer-tracing, vía el
     Propagator W3C que trae el bridge OTel) inyecta el traceparent
  3. El propio SenderContext hace record.headers().add("traceparent", ...)
  4. El mensaje sale a Kafka con la cabecera ya puesta

CONSUMIDOR (@KafkaListener, con listener.observation-enabled)
  1. El container abre una Observation envolviendo un
     KafkaRecordReceiverContext(ConsumerRecord), ANTES de invocar el listener
  2. El handler EXTRAE "traceparent" de record.headers()
  3. Restaura ese contexto como el activo del hilo — mismo traceId
  4. Se invoca el método @KafkaListener: cualquier log ahí ya sale correlacionado
```

`KafkaRecordSenderContext extends SenderContext<ProducerRecord<?,?>>` y
`KafkaRecordReceiverContext extends ReceiverContext<ConsumerRecord<?,?>>`: son la
implementación de Kafka de las piezas genéricas que Micrometer Tracing usa para
inyectar/extraer contexto de cualquier transporte. No hay `ObservationRegistry` cableado a
mano en ningún micro del monorepo — los dos flags en YAML bastan porque Boot autoconfigura
esas piezas cuando los ve activos.

**Por qué esto NO basta para el outbox (y por qué existe el Span Link, §Límites de diseño
arriba)**: este mecanismo depende de que exista un `ProducerRecord` en vuelo en el que
inyectar la cabecera — solo puede propagar contexto DENTRO del mensaje que se está enviando
en ese instante. El patrón Outbox rompe esa condición a propósito: el commit del evento (hilo
de la petición) y el `send()` (hilo del `@Scheduled` del relay, minutos o segundos después,
sin ninguna llamada Kafka en curso que conecte ambos) son dos eventos separados por una BD de
por medio. No hay mensaje al que inyectarle nada en el momento del commit — el propagador de
Kafka no tiene qué propagar. Por eso el `traceparent` se persiste como columna (única forma
de cruzar ese hueco) y el relay lo usa como **Span Link**, no como continuación de traza: es
la réplica, a nivel de aplicación, de lo que este mecanismo hace gratis cuando el envío es
inmediato.

## Patrón de instrumentación por micro (Boot 3.5 — plantilla: user-ms)

user-ms no tiene `spring-boot-starter-opentelemetry` (es de Boot 4): sus piezas se montan a
mano. **Las 3 señales funcionan igual** — la asimetría que el plan daba por probable
("user-ms sin logs en Loki hasta subirlo a Boot 4") **no existe**: Boot 3.5 ya trae
`OtlpLoggingAutoConfiguration`. Diferencias reales con la plantilla Boot 4:

1. **Pom del bootstrap**: en vez del starter, tres dependencias — `opentelemetry-exporter-otlp`
   (sirve trazas **y** logs), `micrometer-registry-otlp` (métricas) y el appender de logback.
   El bridge `micrometer-tracing-bridge-otel` ya estaba.
2. **Versión del appender = la del SDK del BOM de Boot**, no la de product-ms:
   instrumentation `2.15.0-alpha` ↔ SDK `1.49` (Boot 3.5); product-ms usa `2.21.0-alpha` ↔
   SDK `1.62` (Boot 4.1). Elegida la alineada, **el gotcha 2 desaparece: aquí NO hace falta
   pin de `api-incubator`** (el appender arrastra el `1.49.0-alpha` correcto). Verificado con
   `mvn dependency:tree`. Regla al subir Boot: mueve el appender con el SDK.
3. **Claves de configuración distintas** (verificadas contra el configuration-metadata de
   Boot 3.5, NO extrapoladas de Boot 4). Todas cuelgan de `management.otlp.*`:
   | Señal | Boot 3.5 (user-ms) | Boot 4.1 (product-ms) |
   |---|---|---|
   | trazas | `otlp.tracing.export.enabled` + `otlp.tracing.endpoint` | `tracing.export.enabled` + `opentelemetry.tracing.export.otlp.endpoint` |
   | logs | `otlp.logging.export.enabled` + `otlp.logging.endpoint` | `logging.export.otlp.enabled` + `opentelemetry.logging.export.otlp.endpoint` |
   | métricas | `otlp.metrics.export.enabled` + `.url` | igual |
4. **`OtelConfig` y el bloque OTEL del `logback-spring.xml`: idénticos** a los de product-ms
   (el install del appender es el mismo; gotcha 3 aplica igual). Mismos toggles por perfil
   (OFF en la capa común, ON en `-local`) y mismo `service.name` desde
   `spring.application.name`.

## Gotchas verificados en el piloto (no los reaprendas)

1. **Trazas y logs exigen endpoint EXPLÍCITO — en Boot 4.1 Y en Boot 3.5**; solo métricas
   tiene default. Sin la clave (→ `http://localhost:4318/v1/...`) el exporter no se crea y
   la señal muere en silencio: en 3.5 está literalmente en un `@ConditionalOnProperty` sobre
   `management.otlp.{tracing,logging}.endpoint`
   (`Otlp{Tracing,Logging}Configurations$ConnectionDetails`); en 4.1, sobre
   `management.opentelemetry.{tracing,logging}.export.otlp.endpoint`. El blog oficial
   sugiere lo contrario; no es así.
2. **Appender alpha desalineado del SDK = `NoSuchMethodError` al arrancar**. En product-ms
   el appender `2.21.0-alpha` arrastra `api-incubator` 1.55 contra el SDK 1.62 del BOM de
   Boot 4.1 → revienta en `SdkConfigProvider`; de ahí su pin. **La causa raíz es el
   desalineamiento, no la falta de pin**: en user-ms y notification-ms se eligió el appender
   que *corresponde* al SDK del BOM y no hizo falta pin ninguno. La correspondencia observada
   (verificada en los tres, no extrapolada): **appender `2.N` ↔ SDK `1.(N+34)`**.

   | Boot | SDK del BOM | appender alineado | ¿pin? |
   |---|---|---|---|
   | 3.5 (user-ms) | 1.49 | `2.15.0-alpha` | no |
   | 4.0 | 1.55 | `2.21.0-alpha` | no |
   | 4.1 (notification-ms) | 1.62 | `2.28.1-alpha` | no |

   Al subir Boot, mover el appender con el SDK y comprobar con `mvn dependency:tree` que
   `opentelemetry-sdk` y `opentelemetry-api-incubator` van a la par — antes de pinchar nada.
3. **Declarar el appender en el xml no basta**: sin el `install()` de `OtelConfig` no hay
   error, solo silencio.
4. **Solo los logs emitidos DENTRO de un span llevan traceId** (los de arranque,
   schedulers fuera de observation, etc. van sin él). Es lo esperado, no un bug.

## Límites de diseño (decisiones, no pendientes)

- **La traza NO cruza el outbox**: el relay publica en su propio hilo/tx, así que HTTP y
  evento son trazas distintas. Correlación entre ambos lados: por `orderId`/`eventId` en
  los logs. Consecuencia del patrón Outbox, no perseguirlo. **Verificado en una compra real
  con order-ms instrumentado** (2026-07-16) — así se ve en Tempo, dos trazas separadas:

  ```
  traza A (checkout)          http post /api/orders  [SERVER, raíz]  80 ms
                                ├─ secured request / authorize / filterchain  [INTERNAL]
                                └─ get · pexpire · del   [CLIENT]  ← carrito en Redis

  traza B (relay del outbox)  task orderOutboxRelay.relayPending  [INTERNAL, raíz]  82 ms
                                └─ arqui.order.events send  [PRODUCER]  40 ms
  ```

  Con notification-ms escuchando, su span de consumo cuelga de la **traza B** (el relay ya
  propaga `traceparent`: tiene `template.observation-enabled`). Es decir: el salto que falta
  entre A y B es el outbox, por diseño — no un fallo de instrumentación. **La traza sí cruza
  servicios cuando la llamada es síncrona** (notification-ms → user-ms, un solo waterfall).

  **Actualización 2026-08-13: siguen siendo dos trazas, pero ya están enlazadas (order-ms y
  product-ms).** A y B no se fusionan —y no deben—, pero la B lleva ahora un **Span Link** a
  la A, así que en Tempo se salta de una a otra sin buscar por `orderId`/`productId` en Loki.
  Cómo (mismo patrón en los dos micros, `product` en vez de `order` en product-ms):

  | Pieza | Dónde |
  |---|---|
  | Columna `traceparent VARCHAR(55)` en `outbox` | order-ms: changeSet `0017`; product-ms: changeSet `0007` |
  | Captura del contexto en el hilo de la petición | `Outbox<Order\|Product>EventPublisher` (mismo commit que el evento) |
  | `OutboxTraceContext` (inject/extract W3C) | módulo `messaging` de cada micro, con `opentelemetry-api` |
  | Span `outbox publish <EventType>` con `addLink()` | `<Order\|Product>OutboxRelay.startPublishSpan` |

  **Link y no parent, deliberadamente**: un ciclo del relay publica hasta 50 eventos de
  peticiones distintas (no hay un padre único que elegir), y colgar el envío de un span
  cerrado hace minutos convertiría el waterfall en una mentira — un raíz de 3 min del que
  cuelga un `send` de 4 ms. Micrometer Observation no expone links: por eso, y solo aquí, el
  relay baja a la API de OpenTelemetry.

  **Casos sin link, ambos normales**: eventos emitidos por un job `@Scheduled` (expiración en
  order-ms), que nacen sin traza de usuario, y filas anteriores al changeSet que añadió la
  columna. El relay publica igual — la observabilidad nunca condiciona la publicación del
  evento (hay IT que lo fija en ambos micros). Con sampling < 1 el `traceparent` guardado
  puede apuntar a una traza que Tempo no recibió: el link existe pero no lleva a ninguna
  parte. Es el precio de no filtrar por `sampled`.

  **Estado (order-ms): verificado en vivo el 2026-08-13.** Compra real contra Postgres/Kafka/
  Tempo del compose (sin Testcontainers): traza A `56cc6c45…` (`http post
  /api/payments/bank-callback`, la petición que dejó el pedido en PAID) y traza B
  `855728a9…` (`task orderOutboxRelay.relayPending`). El span `outbox publish OrderPaid` de B
  trae `LINK -> traceId: 56cc6c45… spanId: 2d0712447b0a8bc4` — exactamente el `traceparent`
  que quedó en la fila de outbox. Cubierto además por `OutboxTraceContextTest` y
  `OutboxSameCommitIT`.

  **Estado (product-ms): implementado y cubierto por test con SDK OTel real en memoria**
  (`ProductOutboxRelayIntegrationTest` — abre un span, publica, y comprueba que el span
  `outbox publish <EventType>` del relay trae el link con el mismo traceId/spanId); **el
  salto entre trazas en la UI de Tempo no se ha verificado en vivo todavía** para este micro
  (sí para order-ms, ver arriba).
- **Retención efímera**: el contenedor lgtm no tiene volumen; recrearlo borra el
  histórico. Aceptado para local (~1-1.5 GB de RAM extra en Docker Desktop).
- **Solo entorno local**: producción real sería otro despliegue del backend; la
  instrumentación de los micros no cambiaría (OTLP).

## Cómo verificar que un micro emite

```bash
# 1) tráfico          2) trazas en Tempo (vía Grafana)
curl -s localhost:8085/api/products/published > /dev/null
open "http://localhost:3000/a/grafana-exploretraces-app"
```

Métricas tardan hasta 1 min (ciclo del registry OTLP); trazas ~5 s; logs ~1 s. Para ver
logs con traceId sin tocar código: subir un logger a DEBUG en caliente por el endpoint
`loggers` del actuator ([conventions.md](conventions.md#logging-unificado-en-los-7-servicios))
y lanzar una petición.

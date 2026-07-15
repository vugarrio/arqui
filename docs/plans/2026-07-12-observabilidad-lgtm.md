# Observabilidad LGTM (Grafana + Loki + Tempo + Prometheus) — Implementation Plan

> **Para agentes:** Plan autosuficiente — decisiones cerradas por ARCH-21 (2026-07-12), el
> ejecutor aplica sin reabrir criterio. Usar `@dev-backend-boot4` para los micros Boot 4 y
> `@dev-java` para user-ms (Boot 3.5). Aplica a **los 6 servicios** (gateway, user,
> catalog, notification, product, order). Referencia técnica obligada:
> [OpenTelemetry with Spring Boot (blog oficial, Boot 4.0)](https://spring.io/blog/2025/11/18/opentelemetry-with-spring-boot)
> — ya enlazada en `docs/architecture.md` §Trazabilidad; **verificar contra ella** el
> contenido exacto del starter y las claves de configuración antes de tocar poms.

**Goal:** Backend de observabilidad local con los tres pilares correlacionados en UNA UI:
un pico en una métrica → trazas de ese intervalo → logs del span con el mismo `traceId`,
todo en Grafana. Hoy las trazas W3C existen pero mueren en el proceso (solo correlación en
logs); no hay collector escuchando.

**Criterio de hecho:** compra E2E en local → en Grafana (`localhost:3000`): (1) métricas
HTTP de order-ms visibles en Explore/Prometheus; (2) la traza de la petición de checkout
en Tempo con el waterfall gateway→order-ms; (3) desde un span de esa traza, salto con un
clic a los logs de Loki filtrados por ese `traceId`, donde se leen los hitos INFO del
pedido. Los 6 servicios aparecen con su `service.name` distinguible.

---

## Decisiones ya tomadas (NO reabrir)

1. **Backend: `grafana/otel-lgtm`** — UN contenedor con Grafana + Loki + Tempo +
   Prometheus + OTel Collector precableados, endpoint OTLP en `:4317` (gRPC) / `:4318`
   (HTTP). Pensado para desarrollo local; producción real sería otro despliegue, pero la
   instrumentación de los micros es idéntica (OTLP = el backend es un enchufe).
2. **Tempo, no Jaeger** (decisión 2026-07-12): Jaeger es excelente pero solo cubre trazas
   y trae UI propia — rompería el flujo métrica→traza→logs en una sola interfaz. Cambiar
   de backend mañana es cambiar un contenedor, no tocar micros.
3. **Los 6 servicios se instrumentan**, con asimetría honesta: los 5 Boot 4 migran al
   starter oficial `spring-boot-starter-opentelemetry` (3 señales); user-ms (Boot 3.5) se
   queda con su vía actual ampliada (trazas + métricas; logs solo si sale barato — §Task 5).
   > **Desmentido al ejecutar (2026-07-16)**: la asimetría no era necesaria — user-ms
   > exporta también logs. Ver §Chunk 3.
4. **La consola local sigue siendo para humanos**: el patrón Logback común
   `[app,traceId,spanId,...]` NO se toca. Los logs viajan a Loki por el appender/exporter
   OTel, ya estructurados. **Esto supersede el disparador "JSON estructurado cuando haya
   collector"** de [2026-07-12-logging-hitos-negocio.md](2026-07-12-logging-hitos-negocio.md):
   con OTLP como transporte, el JSON en consola no hace falta nunca — no implementarlo.
5. **`service.name` por micro obligatorio** (resource attributes): sin él, los 6 servicios
   son un pegote indistinguible en Grafana. Usar el nombre corto (`gateway`, `user-ms`,
   `order-ms`…), alineado con el `app` del patrón de logs.
6. **Sampling 1.0 en local** (`management.tracing.sampling.probability: 1.0`): en una demo
   el muestreo por defecto (0.1) te haría "perder" 9 de cada 10 compras en Tempo.
7. **La traza NO cruza el outbox por diseño**: el relay publica en su propio hilo/tx, así
   que el flujo HTTP (checkout) y el flujo de evento (relay→Kafka→consumer) son trazas
   distintas. No perseguir ese "hueco": es consecuencia del patrón Outbox. Correlacionar
   ambos lados se hace por `orderId`/`eventId` en los logs (plan de hitos). Instrumentar
   spans de Kafka consumer (observation de spring-kafka) es opcional, no criterio de hecho.
8. **Orden recomendado**: ejecutar ANTES el plan de hitos de negocio (sin líneas INFO,
   Loki une ruido). No es bloqueante técnicamente.

## Hallazgos del piloto en product-ms (2026-07-12, verificado E2E)

**Estado 2026-07-16: 5 de 6 servicios instrumentados y verificados E2E** — product-ms (piloto,
commit `6ba4e2b`), y user-ms, notification-ms, order-ms y gateway (2026-07-16). **Solo queda
catalog-ms** del Chunk 2.

**El criterio de hecho (Chunk 5) está CUMPLIDO**: compra completa por el gateway (registro →
catálogo → carrito → checkout → pago → DELIVERED) → `X-Trace-Id` de la respuesta → waterfall
`gateway → order-ms` en Tempo → salto a los logs de Loki de ambos servicios por `trace_id` →
métricas de los 5 en Prometheus con `service.name` distinguible. Único matiz: se hizo con
producto **digital** (uno físico exige dirección de envío, 422) y sin catalog-ms, que sigue
sin instrumentar.

> **Decisión 7 confirmada por evidencia**: en la compra real con order-ms instrumentado, el
> checkout (`http post /api/orders`, raíz) y el relay (`task orderOutboxRelay.relayPending`
> raíz → `arqui.order.events send` PRODUCER) salen como **dos trazas distintas** — el outbox
> corta la traza, tal como el plan predijo. Lo que sí cruza es la llamada **síncrona**:
> notification-ms → user-ms sale en un único waterfall. Son cosas distintas y ambas están
> ahora verificadas. El conocimiento operativo consolidado — patrón de
instrumentación paso a paso, toggles por perfil, gotchas verificados (endpoints
obligatorios de trazas/logs en Boot 4.1, pin de `opentelemetry-api-incubator`, install del
appender) y URLs — vive en **[../observability.md](../observability.md)**, que es la
fuente de verdad para el ejecutor de los micros restantes. Los ficheros de product-ms
(pom padre + boot, `OtelConfig`, logback-spring.xml, application*.yml) son la plantilla.

## Estado de partida (inventariado 2026-07-12)

| Servicio | Deps hoy | Cambio |
|---|---|---|
| gateway, notification, product, order (Boot 4) | `spring-boot-micrometer-tracing-opentelemetry` + `micrometer-tracing-bridge-otel` | sustituir el par por `spring-boot-starter-opentelemetry` |
| catalog (Boot 4) | lo anterior + `micrometer-registry-otlp` + `spring-boot-micrometer-tracing-test` | ídem; retirar `micrometer-registry-otlp` si el starter ya exporta métricas (verificar); conservar `-test` |
| user-ms (Boot 3.5) | `micrometer-tracing-bridge-otel` + `opentelemetry-exporter-otlp` | trazas casi listas: solo config de endpoint; añadir `micrometer-registry-otlp` para métricas |
| docker-compose | stubs comentados de prometheus/grafana (~línea 245) | reemplazar por `otel-lgtm` |

---

## Chunk 1: Backend en el compose

### Task 1: Servicio `lgtm` en `docker/docker-compose.yml`

- [ ] Reemplazar los stubs comentados de prometheus/grafana por:
      `grafana/otel-lgtm` (fijar tag concreto, no `latest`), puertos `3000:3000` (Grafana),
      `4317:4317` y `4318:4318` (OTLP). Sin volúmenes: retención efímera es aceptable en
      local (decisión: si se recrea el contenedor, se pierde histórico — OK).
- [ ] Arrancar y verificar: `localhost:3000` responde (anónimo/admin según defaults de la
      imagen) y los datasources Loki/Tempo/Prometheus vienen precableados.
- [ ] Nota de RAM en el README/compose: ~1-1.5 GB extra; revisar el límite de Docker Desktop.

## Chunk 2: Migración de los 5 Boot 4 al starter oficial

> **order-ms EJECUTADO y verificado E2E (2026-07-16)** con una **compra real** (registro →
> carrito → checkout → pago → DELIVERED): 3 señales OK (354 métricas, hitos INFO en Loki por
> `trace_id`, trazas en Tempo) y **la decisión 7 queda demostrada**, no solo afirmada: el
> checkout y el relay del outbox salen como **dos trazas separadas** (waterfalls en
> observability.md §Límites). Sin pin (appender `2.28.1-alpha` ↔ SDK 1.62). Ya tenía
> `observation-enabled` en listener y template. 190 tests verdes, ArchUnit incluido —
> **ojo: los ITs exigen las env vars de Testcontainers/Rancher** (`DOCKER_HOST=unix://~/.rd/docker.sock`
> + `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`) o fallan los 28 por Docker,
> no por código.
>
> **notification-ms EJECUTADO y verificado E2E (2026-07-16)**, con dos extras sobre el guion:
> (1) subido antes de Boot **4.0.5 → 4.1.0** (+ springdoc 3.0.2 → 3.0.3) para alinearlo con
> el resto de Boot 4 — 13 tests verdes con la subida sola, antes de tocar observabilidad;
> (2) **`spring.kafka.{listener,template}.observation-enabled: true`**, que el plan daba por
> "opcional": en un micro cuyo trabajo entra por Kafka no lo es — sin el span del consumer no
> hay traza del flujo real ni traceId en sus hitos de negocio. Ya lo tenía order-ms.
> **Sin pin de `api-incubator`**: appender `2.28.1-alpha` ↔ SDK 1.62 (ver observability.md).
> Verificado: `OrderPaid` publicado a mano → span CONSUMER raíz en Tempo + spans de user-ms
> en la MISMA traza (waterfall cross-service) + 5 hitos INFO en Loki por `trace_id` +
> `spring_kafka_listener_milliseconds_count` en Prometheus. Pendientes: gateway, catalog, order.

### Task 2: Poms (gateway, catalog, notification, product, order)

- [ ] En cada pom: quitar `spring-boot-micrometer-tracing-opentelemetry` y
      `micrometer-tracing-bridge-otel`; añadir `spring-boot-starter-opentelemetry`.
      En catalog, decidir `micrometer-registry-otlp` según lo que el starter ya traiga
      (blog oficial); conservar `spring-boot-micrometer-tracing-test`.
- [ ] `mvn verify` por micro: los tests de trazas existentes deben seguir en verde (el
      bridge viene ahora vía starter — el gotcha de la dependencia doble muere aquí;
      actualizar la nota en architecture.md, ver Task 7).

### Task 3: Configuración (application.yml / application-local.yml de cada boot)

- [ ] `service.name` por micro vía resource attributes (clave exacta según blog oficial;
      en Boot 4 es del estilo `management.opentelemetry.resource-attributes.service.name`).
- [ ] `management.tracing.sampling.probability: 1.0` en `-local`.
- [ ] Endpoints OTLP: el default del starter apunta a `localhost:4318` — con el LGTM en el
      compose ya hay quien escuche; solo definir claves si el default no encaja.
- [ ] **No tocar** el baggage existente (`remote-fields: x-user-id, x-external-request-id`)
      ni, en el gateway, `spring.reactor.context-propagation: auto`.
- [ ] Logs → Loki: verificar si el starter autoconfigura el export de logs OTLP o si exige
      appender OTel en `logback-spring.xml`. Si hay que tocar el xml: es **idéntico en los
      6** por convención — cambiarlo en todos a la vez o en ninguno (conventions.md §Logging).

## Chunk 3: user-ms (Boot 3.5, vía asimétrica) — **EJECUTADO y verificado E2E (2026-07-16)**

> **La asimetría no se materializó: user-ms exporta las 3 señales, logs incluidos.**
> Boot 3.5 ya trae `OtlpLoggingAutoConfiguration`, así que la Task 5 salió barata y no
> hubo que aceptar el recorte. Patrón Boot 3.5 completo (claves distintas a las de Boot 4,
> regla de versión del appender) en [../observability.md](../observability.md).

### Task 4: Trazas + métricas

- [x] Trazas: bridge ya presente; descomentado `opentelemetry-exporter-otlp` y configurado
      `management.otlp.tracing.endpoint` (+ export.enabled por perfil). Sampling 1.0 movido
      a `-local` (estaba en la capa común, contradiciendo su propio comentario de "reducir
      en producción"; ahora cloud hereda el 0.1 por defecto).
- [x] Métricas: añadido `micrometer-registry-otlp` + `management.otlp.metrics.export.url`.
      Verificadas en Prometheus: `http_server_requests_milliseconds_count{job="arqui-user-ms"}`.

### Task 5: Logs de user-ms — salió barato: HECHO

- [x] Añadido el appender al `logback-spring.xml` (bloque idéntico al de product-ms: el xml
      sigue siendo común) + `OtelConfig` con el `install()`. **Sin pin de `api-incubator`**:
      con el appender alineado al SDK del BOM (2.15 ↔ 1.49) el gotcha 2 no aparece.
- [x] Verificado E2E: login real → traza en Tempo (5 spans, `service.name=arqui-user-ms`) →
      salto a Loki por `trace_id` → 4 líneas de ese login. Las 3 señales correlacionadas.

## Chunk 4: Grafana y correlación

### Task 6: Verificar el flujo métrica→traza→logs — **HECHO**

- [x] Datasources precableados y el salto trace→logs **funciona sin tocar nada**: el datasource
      de Tempo trae `tracesToLogsV2` genérico (mapea `service.name`→`service_name` y filtra
      `trace_id = "${__trace.traceId}"`), así que sirve para cualquier micro nuevo sin cablearlo.
      Verificado a mano contra los 5 servicios instrumentados.
- [x] En la imagen LGTM los datasources vienen precableados; verificar que Tempo tiene
      activado el salto "trace to logs" hacia Loki (filtro por traceId y service.name).
      Si falta, configurarlo en el datasource de Tempo.
- [ ] No construir dashboards elaborados: Explore es suficiente como criterio de hecho.
      (Dashboards/alerting: fuera de alcance.)

### Task 7: Documentación

- [x] `docs/architecture.md` §Trazabilidad: describe el LGTM del compose, el starter oficial,
      la vía user-ms y la decisión 7 con la evidencia de los waterfalls. El gotcha de las dos
      dependencias queda acotado a catalog-ms (el único que aún lo sufre).
- [x] `docs/observability.md`: fuente de verdad operativa — plantilla por versión de Boot,
      regla appender↔SDK, toggles, gotchas y los waterfalls verificados.
- [x] `docs/conventions.md` §Logging: el transporte a Loki es OTLP y el disparador de JSON
      estructurado queda cerrado (decisión 4). Era una trampa activa: decía "activar
      `logging.structured.format.file: ecs` cuando exista aggregador" y el aggregador ya
      existe — alguien lo habría implementado por leerlo.
- [ ] README/arranque: cómo abrir Grafana y un ejemplo de búsqueda por traceId
      (`start-all.sh` ya imprime las URLs; falta el ejemplo de búsqueda por `X-Trace-Id`).

## Chunk 5: Verificación E2E (criterio de hecho) — **CUMPLIDO (2026-07-16)**

> Hecho con **curl contra el gateway**, no desde la web, y con **producto digital** (uno
> físico exige dirección de envío → 422). catalog-ms no participa: sigue sin instrumentar.
> El pedido llegó a **DELIVERED** (entrega digital automática tras PAID).

- [x] Stack arriba: compose + gateway, user-ms, product-ms, order-ms (notification-ms se
      verificó aparte, en su propio E2E de `OrderPaid`). Web no: se usó curl.
- [x] Compra completa por el gateway: registro → catálogo → carrito → checkout → pago →
      DELIVERED. (Usuario nuevo vía `POST /api/auth/register`: los semilla no valen —
      admin@empresa.com es solo ROLE_ADMIN.)
- [x] `X-Trace-Id` capturado de la respuesta del checkout (`98b040bb…`).
- [x] Tempo: waterfall `gateway → order-ms` — `http post` [SERVER, raíz, 122 ms] →
      `HTTP POST` [CLIENT, 116 ms] → `http post /api/orders` [SERVER, 114 ms] → spans
      CLIENT de Redis. Salto a Loki por `trace_id` con líneas de **ambos** servicios: el
      access log del edge (`POST /api/orders 201 122ms`, latencia que cuadra con el span
      raíz) y los hitos INFO del pedido.
- [x] Prometheus: los 5 servicios instrumentados reportan con `service.name` distinguible
      (`arqui-gateway`, `arqui-user-ms`, `arqui-product-ms`, `arqui-order-ms`,
      `arqui-notification-ms`). order-ms: 354 métricas, los 7 endpoints de la compra con sus
      contadores. **Ojo con el gateway**: sus `http_server_requests` salen con `uri=UNKNOWN`
      (WebFlux no mapea el tráfico proxificado); la visibilidad por ruta está en
      `spring_cloud_gateway_requests_milliseconds_count{routeId="order"}`.
- [x] ~~Verificar que los 6 servicios reportan~~ → **5 de 6**; falta catalog-ms, el único
      que sigue con el par antiguo de dependencias.

---

## Fuera de alcance (con disparador)

- **Dashboards y alerting** (SLOs, paneles por servicio) → cuando haya una necesidad
  operativa concreta; Explore cubre el aprendizaje.
- **Producción real** (LGTM desplegado en serio, retención, autenticación de Grafana,
  Grafana Cloud/Datadog) → no existe entorno prod en este repo.
- **Spans de Kafka consumer/producer** (observation de spring-kafka) → opcional; recordar
  la decisión 7 antes de intentarlo.
- **billing-ms** → cuando se implemente, nace directamente con
  `spring-boot-starter-opentelemetry` (añadir nota a su design.md al implementarlo).

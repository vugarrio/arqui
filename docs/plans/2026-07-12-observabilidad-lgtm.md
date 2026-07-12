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

El piloto (compose + product-ms con las 3 señales en Grafana) dejó cuatro gotchas que el
ejecutor de los micros restantes debe replicar tal cual:

1. **Endpoints de trazas y logs SON OBLIGATORIOS**: solo métricas tiene URL por defecto
   (`OtlpMeterRegistry` → localhost:4318). Sin `management.opentelemetry.tracing.export.otlp.endpoint`
   y `management.opentelemetry.logging.export.otlp.endpoint` explícitos, Boot 4.1 no crea
   el exporter y la señal muere en silencio (el blog oficial sugiere lo contrario — no es así).
2. **Pin de `opentelemetry-api-incubator`**: el appender `opentelemetry-logback-appender-1.0`
   (2.21.0-alpha) arrastra un api-incubator 1.55 incompatible con el SDK 1.62 del BOM de
   Boot 4.1 → `NoSuchMethodError` en `SdkConfigProvider` al arrancar. Pinear `1.62.0-alpha`
   en el dependencyManagement del parent (ver pom de product-ms).
3. **El appender hay que instalarlo**: declarar `OpenTelemetryAppender` en logback-spring.xml
   NO basta; sin el bean `OpenTelemetryAppender.install(openTelemetry)` (ver `OtelConfig` de
   product-ms) los logs se descartan en silencio.
4. **Toggles por perfil verificados** (claves canónicas Boot 4.1, deprecadas comprobadas):
   `management.otlp.metrics.export.enabled`, `management.tracing.export.enabled`,
   `management.logging.export.otlp.enabled`. Patrón aplicado: OFF en la capa común de
   application.yml, ON en `-local`. `service.name` sale solo de `spring.application.name`
   (no hace falta resource-attributes).

Referencia de la migración completa: los ficheros de product-ms (pom padre + boot, OtelConfig,
logback-spring.xml, application*.yml) son la plantilla para los demás micros.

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

## Chunk 3: user-ms (Boot 3.5, vía asimétrica)

### Task 4: Trazas + métricas

- [ ] Trazas: ya tiene bridge + `opentelemetry-exporter-otlp`; configurar/verificar
      `management.otlp.tracing.endpoint: http://localhost:4318/v1/traces` y sampling 1.0
      en local.
- [ ] Métricas: añadir `micrometer-registry-otlp` +
      `management.otlp.metrics.export.url: http://localhost:4318/v1/metrics`.

### Task 5: Logs de user-ms — solo si sale barato

- [ ] Si el Chunk 2 acabó añadiendo un appender OTel al `logback-spring.xml` común,
      user-ms lo hereda con la dependencia del appender (`opentelemetry-logback-appender`)
      y listo. Si el starter Boot 4 lo resolvió sin tocar el xml, **aceptar la asimetría**:
      user-ms sin logs en Loki hasta su subida a Boot 4 (documentarla en architecture.md).

## Chunk 4: Grafana y correlación

### Task 6: Verificar el flujo métrica→traza→logs

- [ ] En la imagen LGTM los datasources vienen precableados; verificar que Tempo tiene
      activado el salto "trace to logs" hacia Loki (filtro por traceId y service.name).
      Si falta, configurarlo en el datasource de Tempo.
- [ ] No construir dashboards elaborados: Explore es suficiente como criterio de hecho.
      (Dashboards/alerting: fuera de alcance.)

### Task 7: Documentación

- [ ] `docs/architecture.md` §Trazabilidad: reescribir "Sin collector todavía" → describir
      el LGTM del compose, el starter oficial en los 5 Boot 4 (el gotcha de las dos
      dependencias queda obsoleto — actualizar esa nota), la vía user-ms y la decisión 7
      (outbox = trazas separadas por diseño).
- [ ] `docs/conventions.md` §Logging: anotar que el transporte a Loki es OTLP y que el
      disparador de JSON estructurado queda cerrado (decisión 4).
- [ ] README/arranque: cómo abrir Grafana y un ejemplo de búsqueda por traceId.

## Chunk 5: Verificación E2E (criterio de hecho)

- [ ] Stack completo arriba (compose + 6 servicios + web).
- [ ] Compra completa desde la web (login → carrito → checkout → pago mock → PAID).
- [ ] Capturar `X-Trace-Id` de la respuesta del checkout.
- [ ] En Grafana: Tempo → buscar la traza → waterfall con spans de gateway y order-ms →
      botón de logs del span → líneas de Loki con ese traceId (hitos INFO del pedido).
- [ ] Explore/Prometheus: `http_server_requests` (o equivalente) filtrado por
      `service.name=order-ms` muestra la petición.
- [ ] Verificar que los 6 servicios reportan con `service.name` distinguible (incluido
      user-ms en trazas/métricas).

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

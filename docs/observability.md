# Observabilidad — LGTM (Grafana + Loki + Tempo + Prometheus)

> **Estado (2026-07-12): PILOTO en product-ms, verificado E2E.** Las 3 señales de
> product-ms llegan a Grafana con correlación traza↔logs. El resto de micros sigue con la
> instrumentación anterior (trazas W3C que mueren en el proceso) — el despliegue completo
> está en [plans/2026-07-12-observabilidad-lgtm.md](plans/2026-07-12-observabilidad-lgtm.md).
> **Los ficheros de product-ms son la plantilla** para migrar los demás.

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

## Patrón de instrumentación por micro (Boot 4 — plantilla: product-ms)

1. **Pom del boot**: `spring-boot-starter-opentelemetry` (sustituye al par
   `spring-boot-micrometer-tracing-opentelemetry` + `micrometer-tracing-bridge-otel`;
   con el starter, ese gotcha de las dos dependencias desaparece) + el appender de logs
   `io.opentelemetry.instrumentation:opentelemetry-logback-appender-1.0` (alpha, asumido).
2. **Pom padre**: pin de `io.opentelemetry:opentelemetry-api-incubator:1.62.0-alpha`
   en `dependencyManagement` (ver gotcha 2).
3. **`OtelConfig` en boot**: bean que llama `OpenTelemetryAppender.install(openTelemetry)`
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

user-ms (Boot 3.5) no puede usar el starter: vía asimétrica (trazas + métricas con sus
dependencias actuales; logs solo si sale barato) — detalle en el plan.

## Gotchas verificados en el piloto (no los reaprendas)

1. **Trazas y logs exigen endpoint EXPLÍCITO en Boot 4.1** — solo métricas tiene default.
   Sin `management.opentelemetry.tracing.export.otlp.endpoint` y
   `management.opentelemetry.logging.export.otlp.endpoint` (→ `http://localhost:4318/v1/...`)
   el exporter no se crea y la señal muere en silencio. El blog oficial sugiere lo
   contrario; no es así.
2. **El appender alpha arrastra `api-incubator` 1.55**, incompatible con el SDK 1.62 del
   BOM de Boot 4.1 → `NoSuchMethodError` en `SdkConfigProvider` al arrancar. De ahí el pin
   del paso 2. Revisar al subir Boot o el appender.
3. **Declarar el appender en el xml no basta**: sin el `install()` de `OtelConfig` no hay
   error, solo silencio.
4. **Solo los logs emitidos DENTRO de un span llevan traceId** (los de arranque,
   schedulers fuera de observation, etc. van sin él). Es lo esperado, no un bug.

## Límites de diseño (decisiones, no pendientes)

- **La traza NO cruza el outbox**: el relay publica en su propio hilo/tx, así que HTTP y
  evento son trazas distintas. Correlación entre ambos lados: por `orderId`/`eventId` en
  los logs. Consecuencia del patrón Outbox, no perseguirlo.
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
`loggers` del actuator ([conventions.md](conventions.md#logging-unificado-en-los-6-servicios))
y lanzar una petición.

# AGENTS.md — arqui-gateway

Punto único de entrada del sistema (`:8080`). **Spring Cloud Gateway clásico (reactivo/WebFlux)**
sobre Boot 4.1 / Java 25 — la única pieza del monorepo con WebFlux (excepción documentada en
[docs/conventions.md](../docs/conventions.md#otras-convenciones-transversales)).

## Qué hace (y qué NO)

- **Routing** `/api/** → micros` (rutas en [application.yml](src/main/resources/application.yml),
  configuración sobre código).
- **CORS centralizado** para los frontends (5173/5174/5175).
- **Validación JWT en el edge** contra el JWKS de user-ms; los micros re-validan
  (defensa en profundidad). `POST /api/auth/**` y `/actuator/**` son públicos.
- **Tracing**: inicia la traza W3C (primer salto), propaga `traceparent` y devuelve el
  traceId al cliente en la cabecera `X-Trace-Id`
  ([TraceIdResponseFilter](src/main/java/com/empresa/gateway/filter/TraceIdResponseFilter.java)).
- **PROHIBIDO añadir lógica de negocio aquí.** Routing, seguridad de edge y cross-cutting.
  Nada más. Un gateway con lógica es el nuevo monolito.

## Rutas

| Entrada | Destino | Transformación |
|---|---|---|
| `/api/auth/**`, `/api/users/**` | user-ms :8081 | `StripPrefix=1` (→ `/auth/**`, `/users/**`) |
| `/api/catalog/**` | catalog-ms :8083 | rewrite a `/api/v1/**` (context-path de catalog) |
| `/api/notifications/**` | notification-ms :8082 | rewrite a `/notifications/**` |

## Estructura

Single-module a propósito: no hay dominio ni casos de uso que proteger con multi-módulo
(criterio del árbol de decisión del repo). `config/` (seguridad) + `filter/` (cross-cutting).

## Convenciones que sí aplican

- Perfiles `application.yml` (rutas, invariante) + `local` (URIs localhost) + `cloud`
  (todo por env: `SERVICES_*_URI`, `JWT_JWKS_URI`) — [docs/conventions.md](../docs/conventions.md).
- Arranque: `start-all.sh` lo compila y lanza; a mano:
  `JAVA_HOME=$(/usr/libexec/java_home -v 25) mvn spring-boot:run`.
- Inspección de rutas en runtime: `GET :8080/actuator/gateway/routes`.

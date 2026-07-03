# Contratos de API — arqui-notification-ms

Este doc **apunta** al contrato; no lo copia (Regla B). Dos superficies: REST clásica y canal SSE.

## REST (OpenAPI)

- Fuente: [`notification-api.yaml`](../arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-rest/src/main/resources/openapi/notification-api.yaml)
- Superficie (solo índice): `/notifications` (crear/listar), `/notifications/bulk`,
  `/notifications/{id}`, `/notifications/{id}/read`.
- Controllers implementan interfaces generadas; lo generado no se edita.

## Canal SSE (no es OpenAPI clásico)

- `GET /notifications/stream` — conexión Server-Sent Events de larga duración.
- El contrato efectivo es el **formato de los eventos emitidos** por
  `WebSseNotificationOutAdapter` (submódulo `-channels`, paquete `web/`): la fuente de verdad
  es esa clase, no el YAML.
- Semántica de reconexión/replay: hoy no hay replay; el diseño previsto está en
  [sse-multipod-fanout.md](sse-multipod-fanout.md) (§ durabilidad y replay).

## Autenticación

- **Sin JWT hoy**: endpoints abiertos. Gap conocido del producto, no una decisión
  ([../../docs/architecture.md](../../docs/architecture.md#autenticación-estado-real)).

## Al cambiar el contrato

1. REST: editar YAML primero, regenerar, compilar.
2. SSE: tratar el formato de evento como contrato público — versionar, no romper.
3. Revisar [dependencies.md](dependencies.md) y Postman del workspace.

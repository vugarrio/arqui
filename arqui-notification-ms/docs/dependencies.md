# Dependencias (impact map) — arqui-notification-ms

## Expone

| Qué | Dónde | Consumidores conocidos |
|---|---|---|
| REST `/notifications` (crear, bulk, consultar, marcar leída) | :8082 | **ninguno interno cableado hoy** |
| SSE `/notifications/stream` | :8082 | **ninguno interno cableado hoy** (pensado para arqui-web) |

> Expuesto sin llamante interno en el monorepo actual
> ([../../docs/architecture.md](../../docs/architecture.md)). Cuando arqui-web u otro micro
> se conecte, añadirlo aquí: esta tabla es la lista de afectados ante cambios de contrato.

## Consume

- **Postgres** `notificationdb` (database-per-service).
- **SMTP** — mailpit :1025 en local (perfil `local`); proveedor real por configurar en despliegue.
- Proveedor de **SMS** — adapter presente (`SmsOutAdapter`); proveedor real por configurar.
- **No** consume eventos de broker: la ingesta por Kafka es diseño futuro
  ([sse-multipod-fanout.md](sse-multipod-fanout.md)), no estado actual.

## Impacto de cambios típicos

- Cambiar `notification-api.yaml` → regenerar; actualizar Postman del workspace
  ([../../docs/postman/](../../docs/postman/)).
- Cambiar el formato de eventos SSE → hoy sin clientes; cuando exista frontend suscrito,
  coordinar versionado del formato con él.
- Escalar a más de un pod → **no soportado** sin implementar el diseño multi-pod (decisión nº 2).

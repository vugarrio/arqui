# Dependencias (impact map) — arqui-user-ms

Qué expone este micro y quién depende de él. Si cambias un contrato, esta es la lista de afectados.

## Expone

| Qué | Dónde | Consumidores conocidos |
|---|---|---|
| REST `/auth/*` (login, register, refresh) | :8081 | arqui-web (`web` y `cms`), arqui-web-vue (legado) |
| REST `/users/*`, `/roles` (JWT requerido) | :8081 | arqui-web (`cms` principalmente) |
| Tokens JWT (identidad del producto) | claim `roles` | cualquier pieza que en el futuro valide JWT |

Contrato exacto: ver [api-contracts.md](api-contracts.md).

## Consume

- **Postgres** `userdb` (database-per-service; nunca otra BD del producto).
- **Nada más**: no llama a catalog-ms ni a notification-ms, no consume ni produce eventos
  de broker (no hay Kafka activo en el monorepo — ver
  [../../docs/architecture.md](../../docs/architecture.md)).

## Impacto de cambios típicos

- Cambiar `user-api.yaml` → regenerar interfaces, revisar `@arqui/shared` en arqui-web
  (cliente API y schemas) y la colección Postman del workspace.
- Cambiar claims o formato del JWT → romperías a cualquier futuro validador externo;
  hoy el impacto es interno + frontend (almacenamiento/refresh del token).
- Cambiar puerto :8081 → actualizar `VITE_API_BASE_URL` en `arqui-web/apps/*/.env` y `start-all.sh`.

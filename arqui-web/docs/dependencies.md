# Dependencias (impact map inverso) — arqui-web

Al revés que los micros: aquí se documenta **qué consume** la web, porque no expone contrato.
Si un micro cambia su API, esta es la lista de lo que se rompe en el front.

## Consume

| Backend | Endpoints | Desde dónde |
|---|---|---|
| user-ms (:8081, `VITE_API_BASE_URL`) | `/auth/login`, `/auth/register`, `/auth/refresh` | `@arqui/shared` → `api/auth.api.ts` (ambas apps) |
| user-ms | `/users/*` | `api/users.api.ts` (CMS) |
| user-ms | `/roles` | `api/roles.api.ts` (CMS) |

- **Único backend consumido hoy: user-ms.** Ni catalog-ms ni notification-ms tienen cliente
  en el front todavía (ver [../../docs/architecture.md](../../docs/architecture.md)).
- Todo el acceso HTTP pasa por el axios de `@arqui/shared` (interceptores de token ahí):
  no crear fetch/axios sueltos en las apps.

## Contrato implícito con user-ms

- JWT con roles en claim `roles` y prefijo `ROLE_` (el guard del CMS lo lee tal cual).
- Los schemas Zod de `@arqui/shared/schemas` duplican *forma* del contrato OpenAPI de user-ms:
  si cambia [`user-api.yaml`](../../arqui-user-ms/docs/api-contracts.md), hay que actualizar
  schemas y types a la vez.

## Impacto de cambios típicos

- user-ms cambia respuesta de `/auth/*` → tocar `auth.api.ts` + store de auth + schemas.
- user-ms cambia claims del JWT → tocar el guard `_authenticated.tsx` del CMS.
- Añadir consumo de catalog/notification → nuevo `*.api.ts` en `@arqui/shared` y **actualizar
  este fichero y el `dependencies.md` del micro correspondiente**.

# Dependencias (impact map inverso) — arqui-web

Al revés que los micros: aquí se documenta **qué consume** la web, porque no expone contrato.
Si un micro cambia su API, esta es la lista de lo que se rompe en el front.

Desde el cutover de fase 1, **todo pasa por el gateway** (`VITE_API_BASE_URL=http://localhost:8080/api`),
nunca directo a un micro. Ver rutas reales en
[arqui-gateway/src/main/resources/application.yml](../../arqui-gateway/src/main/resources/application.yml).

## Consume

| Backend | Ruta gateway | Endpoints | Desde dónde |
|---|---|---|---|
| user-ms | `/api/auth/**` (StripPrefix=1 → user-ms ve `/auth/**`) | `/auth/login`, `/auth/register`, `/auth/refresh` | `@arqui/shared` → `api/auth.api.ts` (ambas apps) |
| user-ms | `/api/users/**` (StripPrefix=1 → user-ms ve `/users/**`) | `/users/*`, `/users/me` | `api/users.api.ts` (CMS), `api/auth.api.ts` (getMe) |
| user-ms | `/api/users/**` | `/roles` — ojo: expuesto por user-ms bajo `/roles`, no `/users/roles` | `api/roles.api.ts` (CMS) |
| product-ms | `/api/products/**` (sin rewrite, misma ruta) | `POST/GET /api/products`, `PUT/POST /api/products/{id}/*`, `GET /api/products/published*` | `api/products.api.ts` (CMS: gestión; web: catálogo público) |

- Todo el acceso HTTP pasa por el axios de `@arqui/shared` (interceptores de token ahí):
  no crear fetch/axios sueltos en las apps.
- Las rutas `/api/products/published` y `/api/products/published/{idOrSku}` son públicas
  (sin JWT); el resto de `/api/products/**` requiere `ROLE_ADMIN`.

## Contrato implícito con user-ms

- JWT con roles en claim `roles` y prefijo `ROLE_` (el guard del CMS lo lee tal cual).
- Los schemas Zod de `@arqui/shared/schemas` duplican *forma* del contrato OpenAPI de user-ms:
  si cambia [`user-api.yaml`](../../arqui-user-ms/docs/api-contracts.md), hay que actualizar
  schemas y types a la vez.

## Contrato implícito con product-ms

- Contrato fuente: [`openapi.yaml`](../../arqui-product-ms/arqui-product-ms-infrastructure/arqui-product-ms-infrastructure-rest/src/main/resources/openapi/openapi.yaml).
- Masterdata (categorías, marcas, IVA) **hardcodeada** en el front fase 1 — no hay endpoint de
  masterdata todavía. Ver comentario de procedencia en
  `packages/shared/src/types/product.types.ts`.
- Error 422 de publicar/editar trae `missing: string[]` — se muestra tal cual en la UI del CMS.
- **No existe `GET /api/products/{id}`** (solo `PUT` en esa ruta individual — verificado con
  `OPTIONS` contra product-ms: `Allow: PUT,OPTIONS`). La ficha del CMS (`productsApi.getProductById`
  en `api/products.api.ts`) busca el producto dentro de `GET /api/products?size=100` filtrando
  client-side por id. Si el catálogo supera ese tamaño, hay que paginar la búsqueda o pedir al
  backend un GET individual — no es una solución definitiva, es el único camino que el contrato
  actual permite.

## Impacto de cambios típicos

- user-ms cambia respuesta de `/auth/*` → tocar `auth.api.ts` + store de auth + schemas.
- user-ms cambia claims del JWT → tocar el guard `_authenticated.tsx` del CMS.
- product-ms cambia el contrato → tocar `api/products.api.ts` + `types/product.types.ts` +
  schemas Zod de `apps/cms/src/features/products`.
- Si aparece el endpoint de masterdata real → quitar el hardcode de
  `packages/shared/src/types/product.types.ts` y sustituir por una query.
- Añadir consumo de catalog/notification → nuevo `*.api.ts` en `@arqui/shared` y **actualizar
  este fichero y el `dependencies.md` del micro correspondiente**.

# arqui-web — Monorepo Frontend (React 19)

Frontend del workspace `arqui`, organizado como **monorepo npm workspaces** con dos aplicaciones independientes y un paquete compartido:

```
arqui-web/
├── apps/
│   ├── web/            ← Web pública (puerto 5174). Tema propio (índigo).
│   └── cms/            ← CMS de administración (puerto 5175). Tema propio (slate).
└── packages/
    └── shared/         ← @arqui/shared: API client, auth store, types, schemas.
                          Sin componentes UI: cada app tiene los suyos.
```

**Independencia real**: cada app tiene su propio Vite, su propio `theme.css`, sus propios componentes shadcn/ui, su build y su deploy. Cambiar el tema o las plantillas de una NO afecta a la otra. Lo único común es la lógica de negocio (`@arqui/shared`).

## Arranque rápido

> Requiere **Node >= 20.19** (Vite 7). Con nvm: `nvm use` (lee el `.nvmrc`). Ojo: si tu default de nvm es Node 18, Vite fallará.

```bash
npm install          # una vez, en la raíz (instala los 3 workspaces)
npm run dev:web      # web pública  → http://localhost:5174
npm run dev:cms      # CMS admin    → http://localhost:5175
```

> El plugin de TanStack Router genera `src/routeTree.gen.ts` en cada app al arrancar. No crear ni commitear ese fichero (está en .gitignore).

## Scripts (raíz)

| Script | Qué hace |
|---|---|
| `npm run dev:web` / `dev:cms` | Dev server de cada app |
| `npm run build` | Build de todos los workspaces (`vite build && tsc -b`) |
| `npm run test` | Tests de todos los workspaces (Vitest) |
| `npm run type-check` | Type-check de todos los workspaces |
| `npm run lint` / `lint:fix` | Biome sobre todo el monorepo |

## URLs

### Web pública (`apps/web`, :5174)

| URL | Página |
|---|---|
| `/` | Home: login/registro sin sesión; saludo + enlace al CMS (solo `ROLE_ADMIN`) con sesión |
| `/register` | Alta de usuario |

El enlace "Ir al panel de administración" es un **enlace externo** a la app CMS (`VITE_CMS_URL`), no una ruta interna.

### CMS (`apps/cms`, :5175)

| URL | Página |
|---|---|
| `/login` | Login del CMS (con aviso si la cuenta no es admin) |
| `/` | Dashboard — requiere sesión + `ROLE_ADMIN` |
| `/users` | Gestión de usuarios — requiere sesión + `ROLE_ADMIN` |

El guard de `_authenticated.tsx` valida **token + `ROLE_ADMIN`** leyendo el claim `roles` del JWT (síncrono). Al ser apps de distinto origen en dev, la sesión NO se comparte entre web y CMS: el CMS tiene su propio login. El backend valida permisos en cada endpoint igualmente — el guard es UX, no la frontera de seguridad.

## Variables de entorno

Cada app tiene su `.env` (plantilla en `.env.example`):

| App | Variable | Valor dev |
|---|---|---|
| web | `VITE_API_BASE_URL` | `http://localhost:8080/api` |
| web | `VITE_CMS_URL` | `http://localhost:5175` |
| cms | `VITE_API_BASE_URL` | `http://localhost:8080/api` |
| cms | `VITE_WEB_URL` | `http://localhost:5174` |

Todas las llamadas pasan por el **gateway** (`:8080`), nunca directas a los micros:

| Prefijo | Micro | Reescritura |
|---|---|---|
| `/api/auth/**`, `/api/users/**` | user-ms | `StripPrefix=1` |
| `/api/catalog/**` | catalog-ms | → `/api/v1/…` |
| `/api/notifications/**` (incluido el stream SSE) | notification-ms | → `/notifications/…` |
| `/api/products/**` | product-ms | sin rewrite |
| `/api/cart|orders|stock|coupons|payments|admin/**` | order-ms | sin rewrite |
| `/api/invoices/**` | billing-ms | sin rewrite |

Fuente de verdad: [arqui-gateway/src/main/resources/application.yml](../arqui-gateway/src/main/resources/application.yml).

## Stack

| Responsabilidad | Librería |
|---|---|
| UI framework | React 19 |
| Build | Vite 7 + npm workspaces |
| Routing | TanStack Router (file-based, type-safe) |
| Server state | TanStack Query 5 (solo CMS) |
| Estado global (auth) | Zustand 5 (en `@arqui/shared`) |
| Componentes UI | shadcn/ui (copiados por app, sin lock-in) |
| Estilos | Tailwind CSS 4 (tema propio por app) |
| Validación | Zod + react-hook-form |
| Testing | Vitest + Testing Library (jsdom configurado por app) |
| Lint/format | Biome |

## Reglas del monorepo

1. Las apps importan de `@arqui/shared` **solo desde el barrel** (`import { ... } from '@arqui/shared'`), nunca de rutas internas del paquete.
2. `@arqui/shared` no contiene componentes UI ni estilos — si algo necesita JSX, vive en la app.
3. Una app nunca importa de la otra. Si dos apps necesitan lo mismo, va a `packages/shared`.
4. Convención de ficheros de componentes: kebab-case (`user-table.tsx`), exports en PascalCase.

## Template base

La base visual del CMS proviene de [shadcn-admin](https://github.com/satnaing/shadcn-admin) (MIT, satnaing): sistema de tema `oklch`, componentes shadcn/ui y sidebar Radix. La lógica de negocio es propia.

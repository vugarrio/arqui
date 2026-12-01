# AGENTS.md — arqui-web

Frontend oficial del producto: monorepo npm workspaces con **dos apps React independientes**
y un paquete compartido. Sustituye al frontend Vue legado, ya retirado y fuera del repo.
**Stack:** React 19 · Vite 7 · TanStack Router/Query · Zustand · shadcn/ui · Tailwind 4 · Vitest · Biome.

## Estructura

| Workspace | Qué es | Puerto dev |
|---|---|---|
| `apps/web` | web pública (home, login/registro) | :5174 |
| `apps/cms` | CMS de administración (requiere `ROLE_ADMIN`) | :5175 |
| `packages/shared` | `@arqui/shared`: API client (axios), auth store (Zustand), types, schemas Zod | — |

## Contexto por tarea

- Arranque, URLs, variables de entorno, stack completo → [README.md](README.md) (fuente de verdad)
- Qué es cada app y sus límites → [docs/overview.md](docs/overview.md)
- Reglas de arquitectura del monorepo front → [docs/architecture.md](docs/architecture.md)
- Qué endpoints del backend consume → [docs/dependencies.md](docs/dependencies.md)
- Tests y comandos → [docs/testing.md](docs/testing.md)
- Por qué React y no Vue (historia de la migración) → [MIGRATION.md](MIGRATION.md)

## Reglas de oro del front

- Una app **nunca** importa de la otra; lo común va a `packages/shared` (sin UI/JSX ahí).
- Importar de `@arqui/shared` solo desde el barrel, nunca rutas internas.
- No crear ni commitear `src/routeTree.gen.ts` (lo genera el plugin de TanStack Router).
- Los guards del router son UX, no seguridad: la frontera real es el backend (user-ms).

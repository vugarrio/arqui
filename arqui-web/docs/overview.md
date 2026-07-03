# Overview — arqui-web

## Qué es

El frontend del producto, partido en **dos aplicaciones con despliegue y tema propios**:

- **`apps/web`** (:5174) — web pública: home con login/registro; con sesión de admin muestra
  un enlace **externo** al CMS (no es ruta interna).
- **`apps/cms`** (:5175) — panel de administración: dashboard y gestión de usuarios;
  exige sesión + `ROLE_ADMIN` en el guard `_authenticated.tsx`.

La independencia es deliberada: cada app tiene su Vite, su `theme.css`, sus componentes
shadcn/ui y su build. Al ser orígenes distintos en dev, **la sesión no se comparte**: el CMS
tiene su propio login.

## Qué comparten (`packages/shared` = `@arqui/shared`)

- `api/` — cliente axios (`VITE_API_BASE_URL`) y llamadas: `auth.api.ts`, `users.api.ts`, `roles.api.ts`
- `stores/` — estado de autenticación (Zustand)
- `schemas/`, `types/` — Zod + tipos del contrato con user-ms
- **Nada de UI**: si algo necesita JSX, vive en la app.

## Relación con el Vue legado

`../arqui-web-vue` (:5173) fue el frontend original; sigue arrancable pero está en retirada.
Decisiones y estado de la migración: [MIGRATION.md](../MIGRATION.md). No añadas funcionalidad allí.

## Fuente de verdad operativa

URLs por página, variables de entorno y stack completo: [README.md](../README.md).

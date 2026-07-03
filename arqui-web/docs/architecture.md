# Arquitectura — arqui-web

Reglas estructurales del monorepo frontend. Lo operativo (arranque, env, stack) está en
[README.md](../README.md); no se repite aquí.

## Fronteras (se rompen en build, no en runtime)

```
apps/web ──┐
           ├──► packages/shared (@arqui/shared)     apps/web ✗──✗ apps/cms
apps/cms ──┘        (solo lógica, sin UI)              (prohibido importarse entre sí)
```

- Una app nunca importa de la otra. Lo común baja a `@arqui/shared`.
- `@arqui/shared` no tiene componentes ni estilos: API client, stores, types, schemas.
- Import solo desde el barrel (`@arqui/shared`), nunca `@arqui/shared/src/...`.

## Routing y autenticación

- **TanStack Router file-based**: las rutas viven en `src/routes/` de cada app;
  `routeTree.gen.ts` es generado (no editar, no commitear).
- Guard del CMS: `_authenticated.tsx` valida token + `ROLE_ADMIN` leyendo el claim `roles`
  del JWT de forma síncrona.
- **El guard es UX, no seguridad**: user-ms revalida permisos en cada endpoint. No "arregles"
  un problema de permisos tocando solo el guard.

## Estado

- **Server state**: TanStack Query (solo en el CMS hoy) — cache de usuarios/roles.
- **Auth**: store Zustand en `@arqui/shared` (token, usuario, refresh).
- No introducir Redux/Context para lo que ya cubren estas dos piezas.

## UI

- shadcn/ui **copiado por app** (sin dependencia de librería): el mismo componente puede
  divergir entre web y cms a propósito (temas índigo/slate).
- Tailwind 4 con `theme.css` propio por app. Cambiar el tema de una app no toca la otra.

## Calidad

- Biome para lint/format (config en la raíz del monorepo front).
- Vitest + Testing Library por app ([testing.md](testing.md)).

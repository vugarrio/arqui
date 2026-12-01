# Migración arqui-web → React

## Contexto
> **Estado (2026-12-01): migración cerrada.** `arqui-web-vue/` y `arqui-catalog-ms/` ya no forman
> parte del repo (ver [README](../README.md#estructura)). Lo que sigue es el registro histórico.

Migración del frontend `arqui-web-vue/` (Vue 3 + PrimeVue) a React.
`arqui-web-vue/` se mantiene activa durante la migración (sigue arrancando en start-all.sh en :5173).
`arqui-web/` (esta carpeta) es el nuevo frontend React — aún vacío, pendiente de scaffold.

## Decisiones tomadas

| Decisión | Elección | Motivo |
|---|---|---|
| Framework | React 19 | Versión actual, no 18 |
| Router | TanStack Router | Type-safe, coherente con filosofía ARCH-21 (compilador como policía) |
| UI base | shadcn-admin (github.com/satnaing/shadcn-admin) | MIT, 12.5k⭐, stack idéntico al elegido |
| UI components | shadcn/ui + Tailwind CSS | Copy-paste, sin lock-in de librería |
| Server state | TanStack Query | Sustituye a Pinia+fetch del Vue |
| Build | Vite | Ya en `templates/react-tanstack/` |
| Tipado | TypeScript | Mismo que el Vue legado |
| Testing | Vitest + Testing Library | Stack estándar Vite |

## Stack completo
```
React 19 + Vite + TanStack Router + TanStack Query
+ shadcn/ui + Tailwind CSS + TypeScript + Vitest
```

## Primer paso
Clonar shadcn-admin en esta carpeta como base:
```bash
git clone https://github.com/satnaing/shadcn-admin.git arqui-web
rm -rf arqui-web/.git
```
Luego adaptar: reemplazar mock data por llamadas reales a los microservicios Java.

## Agents y skills disponibles (proyecto)
- `.claude/agents/react-expert.md` — agent principal para la migración
- `.claude/skills/` — react, react-19, react-hooks, react-patterns, react-performance,
  tanstack-router, tanstack-query, shadcn-ui, tailwindcss, typescript, vitest
- MCP `documentation` — conectado (global), da acceso a docs oficiales en tiempo real

## Microservicios backend (ya existentes)
| Servicio | Puerto | Descripción |
|---|---|---|
| arqui-catalog-ms | :8080 | Catálogo (países, provincias...) |
| arqui-user-ms | :8081 | Usuarios, roles, JWT |
| arqui-notification-ms | :8082 | Email, SMS, SSE |

---

## Reestructuración a monorepo (2026-07-03)

La SPA única se separó en **npm workspaces** para cumplir el objetivo de dos módulos
independientes con templates y estilos propios:

- `apps/web` — web pública (:5174, tema índigo propio)
- `apps/cms` — CMS de administración (:5175, tema slate propio, guard token + ROLE_ADMIN)
- `packages/shared` — `@arqui/shared`: axios + interceptores, authStore, types, schemas Zod

Arreglos incluidos en la reestructuración:
- Guard del CMS ahora valida `ROLE_ADMIN` (leído del claim `roles` del JWT), no solo el token
- Eliminadas ~28 clases `*-[hsl(var(--x))]` inválidas (el tema es oklch) → tokens Tailwind (`text-muted-foreground`)
- Borrado código muerto: `src/index.css` (tema HSL antiguo), `lib/cookies.ts`, `config/fonts.ts`
- Vitest configurado por app (jsdom + setupFiles); `handle-server-error` conectado al QueryCache del CMS
- `AuthDebugPanel` solo se renderiza en desarrollo (`import.meta.env.DEV`)
- Nomenclatura unificada a kebab-case en ficheros de componentes
- Eliminadas dependencias sin uso: date-fns, msw, postcss, @radix-ui/react-switch

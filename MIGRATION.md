# Migración arqui-web → React

## Contexto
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

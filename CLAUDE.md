# Contexto del proyecto — Monorepo `arqui`

Antes de actuar sobre cualquier tarea, carga el contexto que necesites desde el router.
**No leas todo:** baja solo al doc relevante para la tarea (ahorra tokens y mejora el foco).

## Punto de entrada
- [AGENTS.md](AGENTS.md) — mapa de los 4 proyectos y reglas de oro
- [docs/index.md](docs/index.md) — router de documentación ("¿qué buscas? → dónde está")

## Cómo navegar
1. Tarea cross-service (cómo hablan los micros) → [docs/architecture.md](docs/architecture.md)
2. Convención común (stack, naming, BD) → [docs/conventions.md](docs/conventions.md)
3. Tarea dentro de un micro → su `AGENTS.md` → su `docs/<lo-relevante>.md`

> El contexto detallado vive en el `docs/` de cada micro, no aquí. Este fichero solo enruta.

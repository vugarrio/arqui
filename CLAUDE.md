# Contexto del proyecto — Monorepo `arqui`

Antes de actuar sobre cualquier tarea, carga el contexto que necesites desde el router.
**No leas todo:** baja solo al doc relevante para la tarea (ahorra tokens y mejora el foco).

## Punto de entrada
- [AGENTS.md](AGENTS.md) — mapa de los proyectos y reglas de oro
- [docs/index.md](docs/index.md) — router de documentación ("¿qué buscas? → dónde está")

## Cómo navegar
1. **Qué hace el código hoy** → al código (`rg`, lectura directa). Es la fuente de verdad
   y no driftea; los docs responden al *porqué*, no al *qué*.
2. Por qué se decidió algo → [design-drivers.md](docs/design-drivers.md), el `decisions.md`
   del micro, [technical-debt.md](docs/technical-debt.md)
3. Tarea cross-service (cómo hablan los micros) → [docs/architecture.md](docs/architecture.md)
4. Convención común (stack, naming, BD) → [docs/conventions.md](docs/conventions.md)
5. Tarea dentro de un micro → su `AGENTS.md` → su `docs/<lo-relevante>.md`

> Si un doc contradice al código, **gana el código** — y avisa del drift.
> El contexto detallado vive en el `docs/` de cada micro. Este fichero solo enruta.

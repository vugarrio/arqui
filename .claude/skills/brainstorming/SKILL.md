---
name: brainstorming
description: Use before creative or ambiguous work — nueva funcionalidad, componentes, cambios de comportamiento — para aclarar intención y diseño antes de tocar código.
---

# Brainstorming

**Objetivo:** que la implementación no empiece hasta que el problema esté entendido y el usuario
haya aprobado el enfoque.

**Restricción dura:** no escribas código, no hagas scaffolding, no invoques una skill de
implementación antes de presentar un diseño y que el usuario lo apruebe. Aplica incluso a tareas
que parecen triviales — ahí es donde más se cuelan supuestos sin examinar.

**Criterio de éxito:** el usuario ha visto 2-3 enfoques con sus trade-offs (con tu recomendación
señalada), ha aprobado uno, y si el diseño merece quedar por escrito, vive en
[docs/plans/](../../../docs/plans/) siguiendo el patrón `YYYY-MM-DD-tema.md` ya usado en este
repo — no crees una convención de carpeta nueva.

## Cómo trabajarlo

- Explora el contexto del proyecto antes de preguntar (código, `AGENTS.md`, `docs/`).
- Pregunta de una en una; prioriza preguntas de opción múltiple sobre abiertas.
- Si la petición mezcla varios subsistemas independientes, dilo antes de refinar detalles:
  puede que haya que descomponerla en piezas con su propio ciclo diseño → plan → implementación.
- Escala el diseño a la complejidad real: una petición pequeña merece unas frases, no una plantilla completa.
- Para diseños con superficie visual (mockups, diagramas de arquitectura, layouts), usa la
  herramienta de visualización disponible en este entorno en vez de describir en texto — decide
  por pregunta si aporta más un diagrama que un párrafo.

El siguiente paso tras la aprobación es `writing-plans`, no otra skill de implementación.

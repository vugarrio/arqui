---
name: test-driven-development
description: Use when implementing any feature or bugfix, before writing implementation code.
---

# Test-Driven Development

**Objetivo:** que cada cambio de comportamiento quede probado por un test que primero falló y
luego pasó por la razón correcta — no por un test escrito después que confirma lo que ya hiciste.

**Restricción dura:** no hay código de producción sin un test que falle primero. Si escribiste
código antes que el test, bórralo y empieza por el test — no lo "adaptes" mirándolo de reojo.
Excepción real: prototipos desechables o config pura; en la duda, pregunta.

**Criterio de éxito:**
- El test falló por la razón esperada (feature ausente, no un typo) antes de escribir el fix.
- El código añadido es el mínimo para pasar ese test — sin funcionalidad extra "por si acaso".
- La suite completa del módulo pasa limpia (sin warnings) antes de dar la tarea por cerrada.
- En dominio puro (`*-domain`), el test no arranca Spring; en el resto, sigue la pirámide
  descrita en el `testing.md` del proyecto afectado.

## Cuándo el test es difícil de escribir

Si montar el test exige mockear medio sistema, el problema suele ser de diseño (acoplamiento),
no del test: simplifica la interfaz antes de forzar el mock. Un bug sin test de regresión no
está arreglado, está escondido — reprodúcelo primero, luego corrige.

Comandos de verificación por proyecto: ver `docs/testing.md` de cada micro o `arqui-web/docs/testing.md`.

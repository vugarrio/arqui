---
name: verification-before-completion
description: Use before claiming work is complete, fixed, or passing — before commits, PRs, o al reportar una tarea como cerrada. Evidencia antes que afirmaciones.
---

# Verification before completion

**Objetivo:** que "tests en verde" o "funciona" sea siempre una afirmación respaldada por una
ejecución reciente, no una expectativa.

**Restricción dura:** no reclames un estado (compila, pasa, arreglado) sin haber ejecutado el
comando que lo demuestra en este mismo turno. "Debería pasar", "tiene buena pinta" o confiar en
el reporte de un subagente sin comprobar el diff no son evidencia.

**Criterio de éxito:** cada afirmación de éxito va acompañada de qué comando se ejecutó y qué
mostró (recuento de tests, exit code, salida del linter). Si algo falla, se reporta el estado
real, no una versión optimista.

## Casos concretos en este monorepo

| Afirmación | Evidencia mínima |
|---|---|
| "Los tests pasan" | salida de `mvn test` / `npm test` con 0 fallos |
| "Compila" | `mvn install` o `mvn verify` con exit 0 — el linter no sustituye al compilador |
| "El bug está arreglado" | el test que reproduce el síntoma original ahora pasa |
| "El subagente terminó la tarea" | revisar el diff real, no solo su reporte |

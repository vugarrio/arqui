---
name: systematic-debugging
description: Use when encountering any bug, test failure, or unexpected behavior, before proposing fixes.
---

# Systematic debugging

**Objetivo:** arreglar la causa raíz, no el síntoma. Un fix que no explica por qué el bug
ocurría tiende a reaparecer en otro sitio.

**Restricción dura:** no propongas un fix sin haber reproducido el problema y entendido por qué
ocurre. Si ya has probado 3 fixes distintos sin éxito, el problema probablemente es de diseño —
para y discútelo en vez de intentar un cuarto parche.

**Criterio de éxito:** puedes explicar en una frase por qué ocurría el bug (no solo dónde
aparecía), el fix va acompañado de un test que reproduce el síntoma original y ahora pasa
(ver `test-driven-development`), y no quedan fixes acumulados sobre síntomas distintos del mismo
problema raíz.

## Cómo llegar a la causa raíz

- Lee el stack trace completo, no solo la última línea.
- Reproduce de forma fiable antes de tocar nada; si no puedes reproducirlo, reúne más evidencia
  en vez de adivinar.
- Revisa qué cambió recientemente (`git diff`, commits recientes, dependencias).
- En sistemas multi-capa (REST → caso de uso → adapter → BD), añade logging en cada frontera
  para ver dónde se rompe el dato antes de asumir dónde está el bug.
- Compara contra un ejemplo que sí funciona en el mismo módulo: la diferencia suele ser la pista.

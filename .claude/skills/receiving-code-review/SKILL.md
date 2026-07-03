---
name: receiving-code-review
description: Use when receiving code review feedback, before implementing suggestions — especially si el feedback parece poco claro o técnicamente cuestionable.
---

# Receiving code review

**Objetivo:** que el feedback se evalúe técnicamente antes de implementarlo, no que se acepte
por cortesía. Encaja con el criterio ARCH-21 de "buscar primero las grietas, no los aplausos" —
también cuando las grietas están en el feedback que recibes.

**Restricción dura:** no implementes una sugerencia sin verificarla contra el código real de
este repo. Si el feedback contradice una decisión ya documentada en un `decisions.md` de un
micro, primero se resuelve esa contradicción — no se pisa la decisión en silencio.

**Criterio de éxito:** cada punto del feedback termina en uno de tres estados — implementado
(con el cambio hecho), rechazado con una razón técnica concreta, o convertido en una pregunta de
aclaración — nunca en un "vale, lo hago" sin haber mirado el código.

## Reglas prácticas

- Si un ítem no está claro, pregunta antes de implementar nada del lote: entender 4 de 6 puntos
  y adivinar los otros 2 suele producir una implementación parcial incorrecta.
- Si el reviewer propone "hacerlo bien" sobre algo sin uso real en el código (`grep` lo confirma),
  plantea eliminarlo (YAGNI) en vez de sobre-implementarlo.
- Sin acuerdo performativo ("¡buena observación!"): o se corrige y se muestra el cambio, o se
  explica técnicamente por qué no.

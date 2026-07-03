# Decisiones activas — arqui-notification-ms

Creado: 2026-07-03. Contexto no inferible del código. Si una propuesta contradice esto,
primero se cambia la decisión aquí.

## 1. Stack adelantado: Java 25 / Boot 4 — deliberado
- Línea Boot 4 del monorepo (con catalog-ms). No bajar de versión "por consistencia"
  ([../../docs/conventions.md](../../docs/conventions.md)).

## 2. SSE single-pod asumido — límite conocido, no bug
- El fan-out SSE es en memoria; solo funciona con 1 pod.
- La evolución multi-pod está **diseñada y decidida** en [sse-multipod-fanout.md](sse-multipod-fanout.md):
  Redis pub/sub para distribución entre pods, Kafka solo para ingesta, Postgres para replay.
- Si implementas esa evolución, sigue ese diseño; no improvises otro (p. ej. Kafka para
  distribución está explícitamente descartado ahí).

## 3. Un adapter por canal en `-channels`
- email/sms/web separados; un canal nuevo no toca los existentes ni el dominio.

## 4. SMTP de desarrollo = mailpit
- `application-local.yml` apunta a mailpit (:1025, UI en el compose). No configurar
  proveedores reales en perfiles locales.

## 5. Eventos de dominio sin broker — estado transitorio aceptado
- `NotificationSentEvent` y compañía existen para cuando haya mensajería; hoy son in-process.
- No añadir producer Kafka "de paso": la ingesta por Kafka es parte del diseño multi-pod
  (decisión nº 2) y se hará completa, no a trozos.

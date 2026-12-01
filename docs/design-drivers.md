# Drivers de diseño — proyecto tienda

Premisas **explícitas** bajo las que se evalúa toda decisión arquitectónica de la tienda.
Sin esto escrito, es imposible distinguir un requisito de una sobreingeniería.

## Premisas de diseño

| Premisa | Valor asumido |
|---|---|
| Producto | Tienda online de productos físicos y digitales |
| Escala de diseño | Picos de campaña (tipo Black Friday): miles de pedidos/hora |
| Organización asumida | Varios equipos, uno por dominio — las fronteras de servicio son fronteras de equipo |
| Realidad actual | 1 desarrollador; objetivo doble: tienda real + **aprendizaje profesional transferible** |

> La escala y el equipo son supuestos de diseño (hoy no existen); los requisitos que imponen
> son **reales y se implementan de verdad**. Cada decisión se juzga contra estas premisas, no
> contra la realidad de 1 dev. Si una premisa cambia, se actualiza aquí y se re-evalúa lo que
> dependía de ella.

## Requisitos del sistema (reales, se implementan al 100%)

- **Eventos con contrato y versionado.** API-first aplica al bus igual que al edge: el esquema
  del evento se define y versiona antes de publicarlo.
- **Patrón Outbox** al publicar (tabla outbox en la BD del productor + relay a Kafka).
- **Idempotencia** en todos los consumidores (tabla de eventos procesados) y DLQ por consumidor.
- **Observabilidad con correlation ids** extremo a extremo (request → evento → consumidor);
  sin esto, depurar consistencia eventual es sufrimiento sin aprendizaje.
- **Contract testing** entre productor y consumidor (además de: dominio puro sin framework,
  integración con Testcontainers, fronteras hexagonales con ArchUnit).
- **Seguridad por defecto: todos los micros validan JWT.** El gap que tenía
  notification-ms pasó de "conocido" a **bloqueante** para la tienda (cerrado en la fase 6).
- **Asíncrono por defecto entre micros.** Ninguna llamada síncrona inter-servicio en el camino
  crítico de compra: el checkout no puede depender de que otro micro esté vivo.
- **Event-carried state transfer.** Los consumidores mantienen réplicas locales de los datos
  ajenos que necesitan (quien publica es la fuente de verdad).
- **Masterdata nunca en camino crítico**: el servicio de masterdata (fase futura) se consumirá
  por eventos o caché, jamás con
  llamada síncrona en caliente — evita el antipatrón *entity service*.

## Aplazado (no ahora — sí más adelante, cuando el sistema lo pida)

- Multi-región / disaster recovery.
- Kubernetes + service mesh (mientras tanto: compose y `start-all.sh` en local).
- Múltiples entornos (dev/pre/pro); hoy solo local.
- **Auditoría de persistencia** (`createdAt`/`updatedAt`/`createdBy`/`updatedBy`): decidida el
  2026-08-09, se implementa en la próxima fase. Alcance, forma y las dos verificaciones previas
  en [§9.3](hexagonal-microservices-conventions.md#93-auditoría--decidido-pendiente-de-aplicar).

No es un descarte: es orden de prioridades. Estas piezas entran cuando haya algo desplegable
que las necesite; montarlas antes sería coste sin retorno. El diseño no debe impedirlas
(nada en los micros puede asumir "solo existirá un entorno" o "solo habrá una instancia").

## Dónde está el diseño que aplica estos drivers

La topología objetivo de la tienda (product-ms, order-ms, servicio de masterdata de una fase futura, flujos de
eventos y fases) vive en [architecture.md](architecture.md#ampliación-tienda--estado-real-por-fases-0-6-implementadas).

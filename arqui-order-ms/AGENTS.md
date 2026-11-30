# AGENTS.md — arqui-order-ms

Carrito, checkout, pedidos, stock/reservas y pago (banco mock) de la tienda: segundo
microservicio nuevo, fase 2 (ver [../docs/architecture.md](../docs/architecture.md#ampliación-tienda--estado-real-por-fases-0-6-implementadas)).
Es el **primer consumer real** del monorepo (`arqui.product.events`) y el dominio más rico:
dos máquinas de estado (`OrderStatus`, `PaymentIntentStatus`), 18 invariantes.
**Stack:** Java 25 · Spring Boot 4.1.x · Maven multi-módulo · paquetes `es.ugarrio.arqui.order`.
Convenciones comunes del monorepo: [../docs/conventions.md](../docs/conventions.md) (no se
repiten aquí).

## Módulos

| Módulo | Qué contiene |
|---|---|
| `arqui-order-ms-domain` | Java puro: agregados `Order`, `StockItem`, `PaymentIntent`, `Cart`, read model `ProductReplica`; `OrderStatus`/`PaymentIntentStatus`/`ReservationState` sellados; VOs y eventos (`OrderPaid`, `OrderExpired`, `OrderShipped`, `OrderDelivered`). **Sin ports** — territorio exclusivo de arch21. |
| `arqui-order-ms-application` | ports `in`/`out` por feature (`cart`, `checkout`, `order`, `payment`, `stock`, `replica`) + 16 casos de uso, sin mediator ni CQRS |
| `arqui-order-ms-infrastructure` | POM agregador con **un submódulo por TIPO DE ADAPTER, nunca por dominio**: `-persistence-jdbc` (Postgres, un sub-paquete por dominio), `-persistence-redis` (carrito efímero), `-rest` (contrato `order-api.yaml` + codegen + controllers), `-client-rest` (HTTP saliente: ACL del banco), `-messaging` (outbox + relay + consumer), `-scheduling` (expiración). Dentro de cada uno, **un sub-paquete por dominio** |
| `arqui-order-ms-bootstrap` | arranque, wiring transaccional, seguridad, `application*.yml` (:8084), Liquibase (11 tablas) |

## Contexto por tarea

- Bounded context, Event Storming (carrito/checkout/pago/stock/réplica), invariantes I-1..I-18 → [docs/analysis.md](docs/analysis.md)
- Diseño técnico: módulos, frontera de `payment`, outbox, consumer, API, integración → [docs/design.md](docs/design.md)
- Contrato REST → [arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-rest/src/main/resources/openapi/order-api.yaml](arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-rest/src/main/resources/openapi/order-api.yaml)
- Contratos de eventos versionados (JSON Schema) → [contracts/](contracts/)

## Reglas de oro del micro

- El módulo `domain` es territorio de arch21: agentes de implementación no lo tocan.
- **Sin Mediator/bus de comandos-queries y sin ports en `domain`** — misma convención que
  product-ms (ver [docs/design.md](docs/design.md#41-ports-por-feature-naming-estricto-viven-en-application)).
- **Spring Data JDBC, no JPA**. Lombok **solo `@Slf4j`** en `application`/`infrastructure`
  (decisión 2026-08-10, supersede el "sin Lombok" del PO 2026-07-06/11 citado aquí antes);
  `domain` sigue sin ninguna anotación de Lombok — lo vigila `domainIsPureJava` en ArchUnit.
- **Frontera de `payment`** (I-18) **y de `promotion`** (I-25): son **fronteras de paquete**, no
  de módulo Maven. Las reglas ArchUnit buscan el segmento `..payment..` / `..promotion..`, así que
  cada adapter las respeta con su sub-paquete: `persistence.payment.*`, `rest.payment.*`,
  `client.payment.*`, `persistence.promotion.*`. Desde 2026-08-09 no hay submódulos `-payment`,
  `-cart` ni `-promotion`: infraestructura se trocea por tipo de adapter (decisión PO que
  revierte la de 2026-07-11). Nadie fuera de esa frontera
  importa `domain.payment` — comparte transacción física con el pedido (misma BD `orderdb`),
  pero se le habla solo por dos interfaces (`HandlePaymentOutcomeUseCase`,
  `AbandonInFlightPaymentUseCase`). Si algún día se extrae a micro (disparadores en
  `architecture.md`), esas interfaces ya son el contrato de eventos.
- **El protocolo del banco lo posee el ACL saliente**: `HmacSigner` vive en `-client-rest` junto a
  `MockBankPaymentGateway`, y `-rest` depende de él para que `PaymentsController` verifique la
  firma del callback. La dirección es `-rest → -client-rest`, nunca al revés.
- **La versión de concurrencia (`@Version`) viaja CON el agregado**: se carga en
  `reconstitute`, nunca se relee de BD antes de guardar. Los adapters sincronizan la versión
  nueva tras `save` con `applyPersistedVersion(long)` — necesario porque `StartPaymentUseCaseImpl`
  guarda el mismo `PaymentIntent` dos veces (create→submit) sin reasignarlo.
- Publicación de eventos siempre vía **outbox** (misma transacción que el agregado); nunca
  publicar directo a Kafka desde un caso de uso.
- **Consumer de `arqui.product.events` idempotente** (`processed_events`) con DLQ propia
  (`arqui.order.dlq.product-events`) — define el patrón para futuros consumers del monorepo.
- **Cero llamadas síncronas a otros micros en el checkout**: precio y stock se validan contra
  réplicas/datos locales (regla dura de [design-drivers.md](../docs/design-drivers.md)).
- El callback del banco mock **no lleva JWT**: se autentica con HMAC-SHA256 (`X-Signature`)
  verificado en el adapter, sobre el body cacheado (`BankCallbackBodyCachingFilter`).
- **Backoffice (fase 4, ROLE_ADMIN)**: superficie `/api/admin/orders/**` (listado
  cross-usuario paginado en BD, detalle, y las transiciones `ship`/`deliver` que expone
  al gestor las `Order.markShipped`/`markDelivered` ya modeladas en fase 2) más
  `GET /api/stock` (consulta batch, sin lock — el pesimista es del checkout). El CMS es el
  único llamante. No emite eventos: nadie los consume aún (llegarán con el transportista).
- Vaciado del carrito y disparo del callback del banco mock: **diferidos a after-commit**
  (`TransactionSynchronization`) — evita que un efecto no transaccional (Redis, HTTP) se vea
  antes de que la transacción de Postgres que lo origina haya confirmado.

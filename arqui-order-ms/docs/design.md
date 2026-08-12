# Diseño técnico — order-ms (fase 2 tienda)

> **Salida de arch21.** Entrada: [analysis.md](analysis.md) (dominio, invariantes I-1..I-18,
> Event Storming, 7 decisiones abiertas), [../../docs/design-drivers.md](../../docs/design-drivers.md)
> (requisitos duros), [../../docs/architecture.md](../../docs/architecture.md) (topología tienda,
> ciclo de vida del pedido, pagos módulo-no-micro), [../../docs/conventions.md](../../docs/conventions.md).
>
> Los módulos `domain` (4 agregados puros) y `application` (ports + casos de uso) ya están
> implementados como parte de este diseño (territorio del arquitecto). `infrastructure` y
> `bootstrap` son esqueleto de POMs con TODOs: territorio del dev (dev-backend-boot4), siguiendo
> este documento.

---

## 1. Estructura de módulos: multi-módulo (salida de `decision-tree`)

> **Evolución 2026-07-11 (decisión PO)**: `infrastructure` pasó de módulo plano a POM
> agregador con submódulos, alineado con el resto del monorepo. Los paquetes Java no
> cambiaron. *(Superado por la evolución de 2026-08-09, justo debajo: aquellos submódulos
> eran por dominio.)*
>
> **Evolución 2026-08-09 (decisión PO): infraestructura se trocea por TIPO DE ADAPTER, no por
> dominio.** Desaparecen `-api`, `-cart`, `-payment` y `-promotion`; quedan seis submódulos
> —`-persistence-jdbc`, `-persistence-redis`, `-rest`, `-client-rest`, `-messaging`,
> `-scheduling`— y **dentro de cada uno, un sub-paquete por dominio**:
>
> ```text
> -persistence-jdbc   persistence/{order,stock,payment,promotion,replica,event}/
>                                 {adapter,entity,mapper,repository}
> -persistence-redis  persistence/cart/adapter/RedisCartRepository
> -rest               rest/{controller,mapper,exception,payment}
> -client-rest        client/payment/   ← ACL del banco (MockBankPaymentGateway, HmacSigner)
> ```
>
> **I-18 e I-25 siguen verdes sin tocar una línea de test**: las reglas ArchUnit buscan el
> segmento de paquete `..payment..` / `..promotion..`, no el módulo Maven. La frontera siempre fue
> de paquete; el submódulo era refuerzo. Por eso el sub-paquete del cupón se llama `promotion` y
> no `coupon`.
>
> El `order-api.yaml` y su codegen se movieron a `-rest` (el submódulo `-api` existía solo porque
> `-payment` devolvía un DTO generado y `-rest` depende de `-payment`: habría ciclo). Con
> `StartPaymentHandler` ya dentro de `-rest`, el problema desaparece por construcción.
>
> Único cambio de test: `springDataRepositoriesAreInternalAndPrefixed` pasa de
> `persistence.repository..` a `persistence..repository..` para cubrir los seis sub-paquetes.

Recorrido del árbol:

```
¿Casos de uso?  12 (UC-01..UC-12) ............... más de 5 → sigo
¿Personas?      realidad 1 dev, pero design-drivers.md manda
                juzgar contra "equipos por dominio" ......... 3+ → sigo
¿Lógica rica?   DOS máquinas de estados sealed (Order 7 estados,
                PaymentIntent 6), 18 invariantes, reservas con
                concurrencia de campaña, outbox + primer consumer
                del monorepo, módulo payment con frontera ..... SÍ → MULTI-MÓDULO
```

**Decisión: multi-módulo.** Y aquí no hay grieta que confesar como en product-ms: order-ms
es **el dominio más rico del monorepo**. No es CRUD disfrazado — es el sitio donde el
compilador-como-policía paga de verdad:

1. **Dos máquinas de estados reales** (`OrderStatus`, `PaymentIntentStatus`), ambas sealed:
   añadir un estado en fase 3-4 (SUSPENDED, PARTIALLY_REFUNDED) rompe la compilación de cada
   `switch` de transición. Un `@Entity` con un `String status` no da ese aviso.
2. **18 invariantes** con consistencia inmediata vs eventual explícita (analysis §4): el
   dominio Java puro sin Spring es lo que impide que un junior meta una llamada a repositorio
   dentro de un agregado.
3. **design-drivers.md manda**: se evalúa contra la premisa de equipos por dominio, no contra
   el dev único (misma lógica que product-ms — cambiar eso es cambiar el documento).
4. **Consistencia del monorepo**: product-ms y los 3 micros existentes son multi-módulo; el
   tooling (ArchUnit, `start-all.sh`) asume esa forma.

**Coste aceptado:** 5 POMs, build +20-50 % sin caché, ceremonia al mover código entre capas.
**ArchUnit se mantiene además** (lo exige design-drivers y aquí vigila algo que el compilador
NO ve: la frontera del módulo payment — sección 1.2).

```
arqui-order-ms/
├── arqui-order-ms-domain/          ← Java 25 PURO: 4 agregados + eventos + excepciones (+ uuid-creator)
├── arqui-order-ms-application/     ← ports (in/out) + casos de uso por feature; depende SOLO de domain
├── arqui-order-ms-infrastructure/  ← adapters: REST (codegen), JDBC, Redis, outbox relay, consumer, scheduler, ACL banco
└── arqui-order-ms-bootstrap/       ← único JAR ejecutable, BeanConfiguration, SecurityConfig, Liquibase
```

> El párrafo original de fase 2 decía que infrastructure iba **plano**, sin submódulos. Lo
> superan las dos evoluciones de arriba: hoy son seis submódulos por tipo de adapter.

Raíz de paquete y groupId Maven **hoy**: `com.arqui.order`.

> **Ya no es la convención objetivo.** Se fijó en el design.md de product-ms y quedó **revocada
> el 2026-08-12**: `com.arqui` presupone la propiedad de `arqui.com`, que no se controla. La
> convención vigente es `groupId` = `es.ugarrio.arqui` y paquete = `es.ugarrio.arqui.order`
> (ver [conventions.md](../../docs/conventions.md#coordenadas-maven-y-raíces-de-paquete)). La
> migración es [D-13](../../docs/technical-debt.md#d-13--coordenadas-maven-y-raíces-de-paquete-sin-unificar);
> mientras no se ejecute, el código nuevo de este micro sigue usando `com.arqui.order`.

### 1.1 Java 25 en el dominio: dónde SÍ y dónde NO

| Elemento | Forma | Por qué |
|---|---|---|
| `Order`, `StockItem`, `PaymentIntent` | clases mutables con factorías (`checkout`/`register`/`create`, `reconstitute`) | roots con ciclo de vida; un record inmutable complicaría la reconstitución desde persistencia |
| `OrderStatus`, `PaymentIntentStatus`, `ReservationState` | **sealed interface** con records por estado | los estados llevan datos distintos (`expiresAt`, `paidAt`, `bankReference`, `failureCode`) y las transiciones se resuelven con `switch` exhaustivo |
| `OrderLine`, `ShippingAddress`, `TaxBreakdown`, `CartLine`, `ProductReplica`, `PaymentAuditEntry`, `StockMovement` | records con validación en compact constructor | VOs/snapshots inmutables con invariantes reales |
| `Money` | record (importe, moneda), admite CERO | I-4; a diferencia del `Money` de product-ms (precio > 0), aquí una cuota de IVA al 0 % es legítima — el `> 0` lo pone quien lo necesita con `isPositive()` |
| `OrderId`, `PaymentIntentId` | records UUID v7 (uuid-creator) | identidad técnica time-ordered |
| `ProductType`, `StockMovementType`, `PaymentAuditType` | enums planos | sin datos, no cambian por fase: sealed sería ceremonia |
| `Cart` | clase mutable de SESIÓN | agregado de segunda categoría (analysis §4): efímero, reconstruible, sin eventos ni outbox |

### 1.2 Frontera interna del módulo `payment`: PAQUETE vigilado por ArchUnit, no módulo Maven

Esta es la decisión de estructura que el analista dejó abierta. **Opciones reales:**

| Opción | Trade-off |
|---|---|
| **Módulo Maven propio** (`arqui-order-ms-payment`) | El compilador vigila la frontera "gratis". PERO: el pedido y el pago comparten la misma transacción física del checkout/callback (decisión 2, §4.4), la misma BD `orderdb`, y la coordinación intent↔order es en proceso. Un módulo Maven aparte fuerza dependencias cruzadas artificiales (application→payment→application) y complica el grafo de beans sin ganar una frontera de despliegue real. Es sobre-modularizar. |
| **Paquete `payment` dentro de domain/application, vigilado por ArchUnit** ✅ elegida | La frontera se expresa donde de verdad está (I-18): las tablas `pay_*` solo las toca el módulo, y order habla con payment por dos interfaces (`HandlePaymentOutcomeUseCase` en dirección payment→order, `AbandonInFlightPaymentUseCase` en dirección order→payment). ArchUnit hace de policía. Cuando aparezca un disparador de extracción (architecture.md: PCI-DSS real, equipo dedicado, múltiples PSPs), esas dos interfaces YA son el contrato de eventos entre micros — la extracción es mecánica, no un rediseño. |

**Materialización en paquetes:**

```
com.arqui.order.domain.payment/       ← PaymentIntent, PaymentIntentStatus, PaymentAuditEntry…
com.arqui.order.domain.shared/        ← OrderId (lo ÚNICO del pedido que payment puede conocer)
com.arqui.order.application.payment/  ← usecase (Start/HandleCallback/Abandon), command
com.arqui.order.application.port.out.payment/  ← BankPaymentGateway (ACL)
```

**Reglas ArchUnit que el dev configurará en bootstrap (ve todos los módulos):**

```java
// I-18: las tablas pay_* / el modelo de payment solo los toca el propio módulo.
noClasses().that().resideOutsideOfPackages("..payment..")
    .should().dependOnClassesThat().resideInAPackage("..domain.payment..");

// El pago no conoce líneas ni stock: solo OrderId (shared) y sus propias piezas.
noClasses().that().resideInAPackage("..domain.payment..")
    .should().dependOnClassesThat()
    .resideInAnyPackage("..domain.order..", "..domain.stock..", "..domain.cart..");

// Frontera bidireccional order↔payment: SOLO por interfaz (ports in), nunca por el modelo.
// (HandlePaymentOutcomeUseCase y AbandonInFlightPaymentUseCase son ese contrato.)
```

El resto de reglas ArchUnit son las estándar del monorepo (dominio sin framework,
application sin infrastructure, naming `UseCase`/`Repository`/`Jdbc*`, prohibido `Dao`/`IXxxService`).

## 2. Diseño del dominio

### 2.1 Agregado `Order` (root) — máquina de estados 1

```
        checkout()                markPaid()           markShipped()   markDelivered()
  ─────────────────────► PENDING_PAYMENT ──► PAID ──────► SHIPPED ──────► DELIVERED
  (CREATED es efímero        │       │        │
   intra-tx: nunca se        │       │        └─ 100 % digital: markPaid() → PAID → DELIVERED directo (A-7)
   persiste en CREATED       │       │
   porque I-6 exige          │       └─ markPaymentFailed() ──► PAYMENT_FAILED (terminal)
   reserva desde el          │
   nacimiento)               └─ expire() ──► EXPIRED (terminal)
                                                        PAID → CANCELLED (con refund, fase 3)
```

- **Líneas snapshot dentro de la frontera** (I-2): `OrderLine` copia sku, nombre, tipo,
  precio unitario (PVP con IVA, A-2), taxRateId, % IVA y digitalAssetRef en el instante del
  checkout. Ningún `PriceChanged` posterior las toca — el % de IVA también se congela.
- **Totales derivados** (I-3): `total` y `taxBreakdown` se calculan en el constructor desde
  las líneas; el desglose es base = importe / (1 + %/100), cuota = importe − base, por tipo.
- **VOs**: `Money` (EUR), `ShippingAddress` (snapshot inmutable, validación sintáctica —
  order-ms no es dueño de direcciones), `TaxBreakdown`.
- `checkout()` valida I-1 (≥1 línea), I-9 (físico exige dirección; digital no la lleva),
  I-14 (clave presente) y nace en `PENDING_PAYMENT` con `expiresAt = now + ventana`.
- **El pedido NO conoce el pago** (I-18): recibe desenlaces (`markPaid`/`markPaymentFailed`)
  vía `HandlePaymentOutcomeUseCase`, nunca el modelo `PaymentIntent`.
- Eventos de dominio: `OrderPaid`, `OrderExpired` (sealed `OrderEvent`), acumulados y
  extraídos con `pullDomainEvents()` en la misma tx que la transición (I-10). Los hechos
  internos (PedidoCreado, ReservaCreada…) **no se modelan**: sin consumidor, serían records
  muertos que acoplarían a la mecánica del checkout.

### 2.2 Agregado `StockItem` (root) + reservas

- Identidad = `productId` de la réplica. Digitales SIN StockItem (disponibilidad infinita).
- `disponible = on_hand − Σ reservas ACTIVE` (I-7): cálculo, nunca columna.
- `ReservationState` sealed: `Active(expiresAt)` → `Confirmed(at)` **xor** `Released(at)`
  (I-8). `Active` lleva vencimiento: no hay reservas eternas.
- `on_hand` solo cambia por `receive()` (entrada gestor), ajuste (fase 3) o
  `confirmReservation()` (venta). Todo cambio acumula un `StockMovement` (I-11) que el caso
  de uso extrae con `pullMovements()`.
- `releaseReservation()` es **idempotente a propósito**: si la reserva ya está resuelta, no-op
  — la carrera timer/callback no debe tumbar ninguna de las dos transacciones.

### 2.3 Agregado `PaymentIntent` (root, módulo payment) — máquina de estados 2

```
CREATED ──submit()──► SUBMITTED ──authorize()──► AUTHORIZED ──refund()──► REFUNDED
   │                      │                          ▲                    (terminal)
   │                      ├──reject()──► REJECTED    │ (callback tardío)
   │                      │             (terminal)   │
   └──────abandon()───────┴──► ABANDONED ────────────┘
                              (ventana vencida)
```

- Del pedido solo conoce su `OrderId` y el importe (I-18). Nadie fuera del módulo toca este
  modelo ni las tablas `pay_*`.
- I-12: `idempotencyKey` única por intento; un intento resuelto jamás se reutiliza (reintento
  = intento nuevo). La clave **viaja al banco como referencia de cobro**: el callback siempre
  correlaciona aunque el proceso muera entre submit y commit (§4.4).
- Toda transición y el callback crudo acumulan `PaymentAuditEntry` → `pay_payment_event`
  (registro auditable: con dinero, "¿qué pasó?" siempre tiene respuesta).
- `authorize()` admite venir de `SUBMITTED` **o `ABANDONED`** (callback tardío → refund
  automático, I-13).

### 2.4 `Cart` (agregado de sesión, Redis) y `ProductReplica` (read model)

- `Cart`: identidad `cartId` (= userId en fase 2, `String` para no cerrar la puerta al
  anónimo de fase 3). Líneas = `productId + cantidad` (I-15): ni precio ni nombre. Sin
  eventos, sin outbox, nunca en transacción con Postgres.
- `ProductReplica`: read model, NO agregado. El carrito y el checkout lo proyectan; el
  consumidor de `arqui.product.events` lo mantiene.

## 3. Resolución EXPLÍCITA de las 7 decisiones abiertas del analista

### Decisión 1 — Mecanismo del timer de expiración (UC-08)

| Opción | Trade-off |
|---|---|
| Redis keyspace notifications | ❌ La verdad de `expires_at` está en Postgres y la liberación de reserva debe ser atómica con `EXPIRED` (analysis lo fija). Un TTL de Redis no puede coordinar una tx de Postgres. |
| Mensajes diferidos (Kafka delay / scheduler externo) | Pieza de infraestructura extra para fase 2; útil a gran escala, prematuro hoy. |
| **Poller `@Scheduled` sobre `expires_at` en Postgres** ✅ | Simple, sin infraestructura nueva, y el índice parcial (`WHERE status='PENDING_PAYMENT'`) lo hace barato. |

**Resuelto:** poller cada ~30 s. Dos casos de uso separan la responsabilidad:
`FindOrdersDueForExpirationUseCase` (lee candidatos con `expires_at <= now`, `LIMIT`) y
`ExpireOrderUseCase` (**una transacción por pedido**: EXPIRED + liberar reserva +
OrderExpired a outbox + abandonar intento en vuelo).

**Comportamiento multi-instancia** (lo que el analista pedía cerrar): **sin claim
distribuido**. `ExpireOrderUseCase.execute()` reconsulta el estado y devuelve `false` como
no-op si el pedido ya no está `PENDING_PAYMENT` (otra instancia lo expiró, o el pago cayó
justo antes). Optimistic locking (`@Version` en `orders`) resuelve la carrera de dos
instancias sobre el mismo pedido: una gana, la otra reintenta y ve el estado ya cambiado →
no-op. Simple y correcto sin Quartz ni ShedLock; si el volumen lo pidiera, ShedLock es el
siguiente paso natural (no hace falta hoy).

### Decisión 2 — Transaccionalidad en la frontera order ↔ payment

| Opción | Trade-off |
|---|---|
| Evento in-process con entrega garantizada (mini-outbox interna intent→order) | Más limpio conceptualmente (desacopla), pero añade una segunda outbox, un relay interno y latencia — piezas para un problema que hoy no existe: comparten proceso y BD. |
| **Misma transacción física** ✅ | El callback abre UNA tx: registra el intent, autoriza, y llama a `HandlePaymentOutcomeUseCase` (que mueve el pedido y confirma la reserva) DENTRO de la misma tx. Un solo commit, coherencia trivial. |

**Resuelto:** misma transacción física, **frontera respetada por interfaz** (no por acceso
al modelo). `HandleBankCallbackUseCaseImpl` (módulo payment) invoca
`HandlePaymentOutcomeUseCase` (módulo order) — dos ports in, cero acoplamiento de modelos.
El día que payment se extraiga a micro, esas interfaces se vuelven el contrato de eventos y
la "misma tx" pasa a ser outbox↔consumer; nada más cambia. **Coste confesado:** si payment
se extrae, hay que reintroducir la garantía de entrega que hoy nos regala el commit único —
pero ese trabajo llega con el disparador de extracción, no antes.

### Decisión 3 — Topic y particionado de `arqui.order.events`

**Resuelto (espejo del patrón `arqui.product.events`):**
- Topic único de contexto: **`arqui.order.events`**.
- **Key = `orderId`** → misma partición → orden por agregado garantizado (OrderPaid antes
  que un futuro OrderCancelled del mismo pedido). Un topic por tipo de evento rompería ese
  orden: descartado.
- Envelope versionado idéntico a product-ms: `eventId` (UUIDv7), `eventType`,
  `schemaVersion`, `occurredOn`, `aggregateId`, `payload`. JSON Schema en
  `arqui-order-ms/contracts/` **antes** de publicar (API-first al bus, driver duro):
  `order-paid.v1.schema.json`, `order-expired.v1.schema.json`.
- Formato JSON (no Avro): mismo criterio que product-ms — un Schema Registry para un topic
  con un consumidor (notification-ms, fase 3) es coste sin retorno; el envelope con
  `schemaVersion` deja la puerta abierta.

### Decisión 4 — Idempotencia del checkout (I-14)

| Aspecto | Resolución |
|---|---|
| Generación de la clave | **En el cliente** (header `Idempotency-Key`, UUID). El doble-clic y el timeout de red son del navegador: la clave debe nacer allí. Viaja en `CheckoutCommand.idempotencyKey`. |
| Almacenamiento | Columna `idempotency_key` en `orders`, **unique (user_id, idempotency_key)**. |
| Respuesta al duplicado | **200 con el MISMO pedido**, no 409. Un reenvío por timeout no es un error del cliente: devolverle su pedido es lo correcto. `CheckoutUseCaseImpl` consulta `findByUserIdAndIdempotencyKey` al entrar y devuelve el existente. |
| Carrera (dos requests simultáneos, misma clave) | El unique constraint es la última línea de defensa: el segundo `save` viola la constraint → el adapter la traduce a "recuperar el pedido ya creado" y devolverlo. |
| Ventana de retención | La clave vive tanto como el pedido (no se purga): un pedido es dato contractual permanente. |

### Decisión 5 — Concurrencia de reservas en campaña (I-7)

| Opción | Trade-off |
|---|---|
| Optimistic locking + reintento sobre `stock_item` | Bajo contención alta (pocos productos calientes, miles de pedidos/hora — el driver de escala exacto), la tasa de colisión dispara reintentos: mucho trabajo tirado. |
| **`SELECT … FOR UPDATE`** (pesimista) ✅ | Serializa las reservas del mismo producto: cada checkout espera su turno, cero trabajo tirado. Es el patrón correcto cuando la contención es LA norma, no la excepción. |

**Resuelto:** lock pesimista. Port out `StockItemRepository.findByIdsLocking(productIds)`.
**Contrato del adapter (clave para no interbloquear):** adquirir los locks **en orden
ascendente de `productId`** (el caso de uso los pasa ya ordenados) — dos checkouts con
productos cruzados no se interbloquean. Documentado en el port y en `CheckoutUseCaseImpl`.
`@Version` en `stock_item` se mantiene igualmente como red para caminos que no pasan por el
lock. Fuera del checkout, confirmar/liberar/recibir usan `findByIdLocking` (un solo producto).

### Decisión 6 — Multi-módulo vs single module

**Resuelto: multi-módulo** (sección 1, salida de `decision-tree`). order-ms tiene el dominio
más rico del monorepo — es el caso donde el patrón se gana con holgura, no por dogma.

### Decisión 7 — `OrderPaid`: ¿email o solo userId?

**Resuelto: solo `userId`, SIN email (schema v1).** Razones:
- El JWT usa `sub` (UUID) sin PII; el pedido **no conoce** el email — meterlo obligaría a
  order-ms a replicar datos de usuario que no le pertenecen.
- **PII en el bus** es un pasivo de privacidad (retención de Kafka, DLQs, logs) que se evita
  si no hace falta.
- Cómo resolverá notification-ms el destinatario (fase 3) es **diseño de fase 3**, y hay
  camino sin tocar este contrato: notification-ms consulta user-ms por `userId` **fuera del
  camino crítico** (ya recibió el evento; una llamada síncrona para pintar un email no viola
  el driver de checkout), o mantiene su propia réplica de usuarios vía eventos de user-ms.
- **Trade-off confesado:** si en fase 3 se decide que notification-ms NO debe depender de
  user-ms en absoluto, habrá que subir a `OrderPaid` v2 con email. El coste de esa migración
  (envelope versionado + consumidor tolerante) es bajo y conocido; congelar hoy el email sin
  saber si se usará es el error peor. **Se versiona cuando se sepa, no antes.**

## 4. Puertos, casos de uso y fontanería de eventos

### 4.1 Ports por feature (naming estricto; viven en `application`)

`domain` es SOLO modelo + eventos + excepciones (sin ports). `application` define sus
fronteras: `port/in/<feature>`, `port/out/<categoría>`, casos de uso en `<feature>/usecase`,
comandos en `<feature>/command`, resultados en `<feature>/result`. **Sin mediator/bus de
comandos** (rechazado como en product-ms): los adapters invocan el port in directo.

```
application/
├── port/in/
│   ├── cart/     AddItemToCart, GetCart, ChangeCartLineQuantity, RemoveCartLine, ClearCart   (UC-01..04)
│   ├── checkout/ CheckoutUseCase                                                              (UC-05)
│   ├── order/    GetOrder, ListMyOrders, FindOrdersDueForExpiration, ExpireOrder,
│   │             HandlePaymentOutcome  ← frontera payment→order                               (UC-08,09 + I-18)
│   ├── payment/  StartPayment, HandleBankCallback, AbandonInFlightPayment ← frontera order→payment (UC-06,07,12 + I-18)
│   ├── stock/    ReceiveStock                                                                 (UC-10)
│   └── replica/  ApplyProductEvent                                                            (UC-11)
├── port/out/
│   ├── persistence/  OrderRepository, StockItemRepository, StockMovementRepository,
│   │                 PaymentIntentRepository, ProductReplicaRepository, ProcessedEventRepository
│   ├── messaging/    OrderEventPublisher                     (el adapter escribe outbox)
│   ├── cart/         CartRepository                          (Redis)
│   └── payment/      BankPaymentGateway                      (ACL banco mock)
├── <feature>/usecase/   XxxUseCaseImpl — SIN @Service/@Transactional
├── <feature>/command/   records
└── <feature>/result/    CartView, PaymentOutcomeResult
```

- **Frontera transaccional = el caso de uso**; los impl no llevan `@Transactional`
  (application sin Spring). bootstrap los declara como beans envueltos en el proxy transaccional
  (patrón user-ms/product-ms). Fronteras transaccionales completas y críticas:
  `CheckoutUseCaseImpl`, `HandlePaymentOutcomeUseCaseImpl`, `HandleBankCallbackUseCaseImpl`
  (misma tx física con el anterior, decisión 2), `ExpireOrderUseCaseImpl`,
  `ApplyProductEventUseCaseImpl`.
- application depende **solo de domain**: el POM es la prueba.
- Adapters (dev, infrastructure): `JdbcOrderRepository`, `JdbcStockItemRepository`,
  `RedisCartRepository`, `OutboxOrderEventPublisher`, `MockBankPaymentGateway`. Prohibido `Dao`,
  `IXxxService` — ArchUnit vigila.

### 4.2 Detalle del checkout (UC-05) — la transacción central

`CheckoutUseCaseImpl`, **una sola tx local** (bootstrap la abre):
1. Idempotencia (I-14): `findByUserIdAndIdempotencyKey` → si existe, devuelve ESE pedido.
2. Relee carrito de Redis; valida cada línea contra la réplica (I-16); toma snapshot (I-2).
   Una línea no comprable lanza `ProductNotPurchasableException` con la lista completa; el
   carrito **no se toca**.
3. Reserva stock físico bajo lock pesimista, **en orden ascendente de productId** (decisión 5).
   Fallo de stock → `InsufficientStockException` → rollback total (I-6, todo o nada).
4. `Order.checkout(...)` → PENDING_PAYMENT con `expires_at`. `save`.
5. **Vaciado del carrito = efecto posterior no transaccional**: `CartRepository.delete()`,
   que el adapter Redis **difiere a after-commit** (`TransactionSynchronization`). Si el
   delete falla, el cliente ve un carrito que ya compró — molesto, no peligroso; I-14 evita
   el pedido doble. Redis y Postgres **nunca en la misma tx**.

### 4.3 Detalle del pago (UC-06/07/12) y la frontera

- `StartPaymentUseCaseImpl`: comprueba dueño + pedido cobrable + I-12 (un intento en vuelo);
  crea `PaymentIntent` CREATED, `save`, luego `submitCharge` al banco (ACL) y `submit()`. El
  save del intent CREATED **precede** al envío: si el banco falla, queda un intento que el
  timer abandonará — nunca un cobro sin registro.
- `HandleBankCallbackUseCaseImpl`: registra el callback crudo SIEMPRE; si el intent ya está
  resuelto (repetido, I-13) → OK sin re-procesar; si no, autoriza/rechaza y cruza a
  `HandlePaymentOutcomeUseCase`. Si el pedido ya expiró (`ORDER_NOT_CHARGEABLE`), ordena
  refund automático (`requestRefund` + `intent.refund()`) — el pedido nunca resucita.
- `AbandonInFlightPaymentUseCaseImpl` (order→payment): al expirar, abandona el intento en
  vuelo; no-op si no hay ninguno.

### 4.4 Outbox

Tabla `outbox` (del esquema del análisis; DDL fino en Liquibase del dev):
```
id UUIDv7 (PK, time-ordered) · aggregate_type ('Order') · aggregate_id
event_type · event_schema_version · payload (jsonb) · created_at · published_at (nullable)
```
- **Escritura**: `OutboxOrderEventPublisher` inserta la fila en la MISMA tx que la transición
  del pedido (I-10).
- **Relay**: poller `@Scheduled` single-threaded, `published_at IS NULL ORDER BY id`, publica
  en `arqui.order.events` (key = orderId), marca tras el ack. At-least-once (los consumidores
  son idempotentes). CDC/Debezium descartado en fase 2: pieza extra para volumen bajo.

### 4.5 Consumer de `arqui.product.events` — PRIMER CONSUMER DEL MONOREPO

Define el patrón que los demás copiarán. Reparto adapter (infra) ↔ caso de uso:

```
[Kafka arqui.product.events]
        │  @KafkaListener (infra, com.arqui.order.infrastructure.messaging)
        ▼
  ProductEventsConsumer
    1. deserializa envelope + payload
    2. TOLERANCIA DE VERSIÓN: schemaVersion desconocida → DLQ (no crash) ─────► arqui.order.dlq.product-events
    3. payload malformado / evento venenoso → DLQ + alerta ───────────────────►  (la réplica sigue viva)
    4. mapea a ProductEventData (sealed) y delega ▼
  ApplyProductEventUseCase (application)  ── UNA tx ──
    5. markProcessedIfNew(eventId) contra processed_events (I-17) → si ya estaba: NO-OP TOTAL
    6. switch EXHAUSTIVO sobre ProductEventData:
        ProductPublished → upsert réplica (+ StockItem a 0 si físico, A-9, idempotente)
        ProductUpdated   → upsert (reemplaza snapshot entero)
        PriceChanged     → updatePrice (JAMÁS toca pedidos, I-2)
        ProductDiscontinued → markDiscontinued (purchasable=false; fila conservada)
```

- **Idempotencia (I-17)** y mutación en la MISMA tx: `processed_events (event_id PK)`. Reemitir
  cualquier evento no duplica réplicas, ni stock items, ni re-aplica precios.
- **DLQ propia** (`arqui.order.dlq.product-events`): un evento venenoso o una `schemaVersion`
  desconocida no paran la réplica de todo el catálogo. Patrón Spring: `DefaultErrorHandler` +
  DLT (o `@RetryableTopic` si se quiere retry escalonado antes de la DLQ).
- **Orden por producto** garantizado por el contrato (key=productId, misma partición): el
  consumidor no reordena.
- **Contract test consumidor↔productor** contra los JSON Schema de
  `arqui-product-ms/contracts/` (driver duro: primer par productor-consumidor real).

## 5. API REST fase 2 (recursos y seguridad; el YAML lo hace api-designer)

Base gateway: `/api/cart`, `/api/orders`, `/api/stock`, `/api/payments`.

| Operación | Método y ruta | Seguridad | UC |
|---|---|---|---|
| Ver carrito | `GET /api/cart` | ROLE_USER | UC-02 |
| Añadir al carrito | `POST /api/cart/items` | ROLE_USER | UC-01 |
| Cambiar cantidad | `PUT /api/cart/items/{productId}` | ROLE_USER | UC-03 |
| Quitar línea | `DELETE /api/cart/items/{productId}` | ROLE_USER | UC-03 |
| Vaciar carrito | `DELETE /api/cart` | ROLE_USER | UC-04 |
| Checkout | `POST /api/orders` (+ header `Idempotency-Key`) | ROLE_USER | UC-05 |
| Mis pedidos | `GET /api/orders` | ROLE_USER | UC-09 |
| Detalle de pedido | `GET /api/orders/{id}` | ROLE_USER (solo el dueño) | UC-09 |
| Pagar / reintentar | `POST /api/orders/{id}/payments` | ROLE_USER | UC-06/12 |
| Entrada de stock | `POST /api/stock/{productId}/receipts` | ROLE_ADMIN | UC-10 |
| **Callback del banco** | `POST /api/payments/bank-callback` | **ver abajo** | UC-07 |
| Backoffice: listar pedidos | `GET /api/admin/orders` (filtro `status`, paginado en BD) | ROLE_ADMIN | fase 4 |
| Backoffice: detalle | `GET /api/admin/orders/{id}` (cualquier dueño) | ROLE_ADMIN | fase 4 |
| Backoffice: marcar enviado | `POST /api/admin/orders/{id}/ship` (PAID→SHIPPED) | ROLE_ADMIN | fase 4 |
| Backoffice: marcar entregado | `POST /api/admin/orders/{id}/deliver` (SHIPPED→DELIVERED) | ROLE_ADMIN | fase 4 |
| Consulta batch de stock | `GET /api/stock?productIds=…` (1..100, sin lock) | ROLE_ADMIN | fase 4 |

Backoffice (fase 4): expone al gestor las transiciones `Order.markShipped`/`markDelivered`
ya modeladas en fase 2 (antes no las invocaba ningún caso de uso, así que el ciclo se
quedaba en PAID). La validación de estado la hace el agregado (409 en transición inválida);
el `@Version` cubre la carrera entre dos gestores. Sin evento de dominio: nadie lo consume
hasta el transportista. El listado admin pagina en BD (`findByStatus(String, Pageable)`),
no en memoria como `listMyOrders`.

- **`cartId` = userId** del JWT (`sub`); el cliente nunca lo envía. El detalle de pedido de
  otro usuario responde **404**, no 403 (no se filtra la existencia de pedidos ajenos —
  implementado en `GetOrderUseCaseImpl`).
- Errores de negocio (mapeo exhaustivo sobre el sealed `OrderException`, switch sin default):
  `ProductNotPurchasableException` → 422 con líneas afectadas; `InsufficientStockException` →
  409 con producto y disponible; transición inválida → 409; not found → 404;
  `PaymentAlreadyInFlightException` → 409.

### Autenticación del callback del banco (decisión que dejó el analista)

El banco mock **no tiene JWT** — es un sistema externo que llama de vuelta. Opciones:

| Opción | Veredicto |
|---|---|
| Sin auth (confiar en la red) | ❌ Cualquiera podría falsear un "pago autorizado" y regalar pedidos. |
| mTLS | Correcto en producción real, pesado para un mock de fase 2. |
| **HMAC de la firma del payload con secreto compartido** ✅ | El banco firma el body con un secreto; el ACL (`MockBankPaymentGateway`) verifica la firma (header `X-Signature`) ANTES de tocar nada. Además, la referencia de cobro debe existir como intent en vuelo. |

**Resuelto:** la ruta `/api/payments/bank-callback` es `permitAll` **en la cadena de
seguridad JWT** (no lleva token), pero el ACL **verifica HMAC** antes de construir el
`BankCallbackCommand`. En el gateway, la ruta se declara pública (no exige JWT). Defensa: sin
firma válida → 401 desde el propio adapter; referencia desconocida → 404. La idempotencia
(I-13) hace inocuo el reenvío.

## 6. Redis para el carrito

```
clave:  cart:{userId}          (fase 2: cartId = userId; A-1')
valor:  JSON [{productId, quantity, addedAt}]   (I-15: solo eso)
TTL:    deslizante ~7 días — RedisCartRepository lo renueva en CADA save/find (A-6)
```

- El `RedisCartRepository` (adapter) es el único que conoce la serialización y el TTL.
- `delete()` **difiere a after-commit** si hay tx activa (checkout): que el commit del pedido
  falle no puede dejar al cliente sin carrito y sin pedido.
- TTL vencido → Redis olvida la clave, sin evento (perder un carrito abandonado no es un
  hecho de negocio que nadie consuma).

## 7. Puntos de integración con el monorepo (checklist para el dev)

| Punto | Valor | Dónde |
|---|---|---|
| Puerto | **8084** | `application.yml` |
| Persistencia | **Spring Data JDBC** (decisión PO): entidades planas + `CrudRepository`, `@Version` optimistic locking; para el lock pesimista, `@Query ... FOR UPDATE` | `infrastructure` |
| BD | `orderdb` (Postgres) + Redis | `orderdb` a `docker/postgres/init/01-create-databases.sql`; Redis ya en compose |
| Gateway | rutas `/api/cart/**`, `/api/orders/**`, `/api/stock/**` → `:8084`; `/api/payments/bank-callback` **pública** (sin JWT) | `arqui-gateway` |
| Seguridad | resource server JWT contra JWKS de user-ms (:8081) — defensa en profundidad; `/api/cart|orders` ROLE_USER, `/api/stock` ROLE_ADMIN, callback permitAll+HMAC | `bootstrap` (SecurityConfig) |
| Kafka | consume `arqui.product.events` (grupo `order-ms`), publica `arqui.order.events` (key=orderId), DLQ `arqui.order.dlq.product-events` | compose ya tiene Kafka :9092 |
| Timer | poller `@Scheduled` ~30 s (decisión 1) | `infrastructure/scheduling` |
| Arranque | entrada con `JAVA_HOME=$JAVA25` + build en install (patrón notification-ms) | `start-all.sh` |
| Perfiles | `application.yml` / `-local` / `-cloud` | `bootstrap` |
| Virtual threads | `spring.threads.virtual.enabled: true` | `application.yml` |
| Liquibase | 11 tablas de orderdb + índice parcial de expiración + siembra `md_tax_rate` (contexto local, A-3), changelogs en `infrastructure-persistence-jdbc` | `bootstrap` (activación) |
| Observabilidad | correlation id extremo a extremo (request → evento → consumer), como el resto del monorepo | `bootstrap` |

## 8. Plan de tests (lo que qa exigirá)

| Nivel | Qué | Herramienta |
|---|---|---|
| Dominio | invariantes I-1..I-18 con JUnit puro, SIN Spring ni mocks: transiciones exhaustivas de las 2 máquinas de estados, desglose de IVA (I-3), disponible = on_hand − reservas (I-7), reserva idempotente al liberar (I-8), digital sin dirección (I-9), TaxBreakdown | JUnit 5 en `domain` |
| Arquitectura | dominio sin framework, application sin infra, naming ports/adapters, **y la frontera del módulo payment (I-18)** — las reglas de la sección 1.2 | ArchUnit en `bootstrap` |
| Integración | checkout todo-o-nada + reserva bajo lock; outbox mismo-commit; relay publica y marca; consumer idempotente (processed_events) + DLQ; callback idempotente (I-13); expiración multi-instancia (dos ExpireOrder concurrentes → un solo EXPIRED) | Testcontainers (Postgres + Kafka + Redis) en `infrastructure` |
| Contrato | cada `OrderPaid`/`OrderExpired` emitido valida contra su JSON Schema de `contracts/`; consumer valida contra `arqui-product-ms/contracts/` | test productor + consumidor en `infrastructure` |
| API | controllers implementan las interfaces generadas; 401/403 por superficie; 404 en pedido ajeno; 422 con líneas no comprables; HMAC del callback | slice tests en `bootstrap`/`infrastructure` |

---

*Pendientes que deja este diseño (para el dev y el PO):* JSON Schemas de `contracts/` antes de
publicar; `orderdb` en el init de Postgres; entrada en `start-all.sh`; DDL Liquibase de las 11
tablas; el YAML OpenAPI (api-designer).

### Decisiones de negocio del PO — RESUELTAS (2026-07-07)

1. **Ventana de pago (15 min): cuenta atrás VISIBLE al cliente.** El detalle del pedido y el
   arranque del pago exponen `expiresAt` (instante ISO-8601) para que el front pinte la cuenta
   atrás. Ventana única (misma en campaña que en día normal) en fase 2 — configurable por
   `order.payment.window` en `application.yml` si se quiere diferenciar más adelante.
2. **Reintentos de pago: máximo 3 intentos** por pedido antes de forzar `PAYMENT_FAILED`.
   `StartPaymentUseCaseImpl` cuenta los `PaymentIntent` no-recuperables del pedido; al 3.º
   rechazo definitivo, el pedido pasa a `PAYMENT_FAILED` (terminal) en vez de seguir en
   `PENDING_PAYMENT`. El pedido expone `paymentAttemptsUsed`/`paymentAttemptsMax` para el front.
3. **Bloqueo por línea descatalogada: 409 con las líneas ofensivas, "quitar y continuar" en el
   front** (criterio de negocio, no se elimina en silencio — respeta el análisis). El checkout
   (y el GET de carrito) devuelven las líneas no comprables con `productId` + motivo
   (`DISCONTINUED` / `NOT_FOUND`); el front ofrece quitarlas en un clic y reintentar. El backend
   nunca purga: el cliente decide.

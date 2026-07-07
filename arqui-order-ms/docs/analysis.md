# Análisis de negocio y dominio — order-ms (fase 2 tienda)

> **Entrada para arch21.** Análisis de dominio sin decisiones técnicas de implementación:
> ni stack, ni módulos Maven, ni mecánica de Kafka — eso es criterio del arquitecto. Aquí se
> define **qué es el negocio de pedidos**, sus fronteras, sus invariantes y sus eventos.
>
> Contexto evaluado contra: [../../docs/design-drivers.md](../../docs/design-drivers.md),
> [../../docs/architecture.md](../../docs/architecture.md) (sección "Ampliación tienda"),
> [../../docs/conventions.md](../../docs/conventions.md), y el contrato real de eventos de
> product-ms ([../../arqui-product-ms/contracts/](../../arqui-product-ms/contracts/)).
>
> **Criterio de hecho de la fase 2**: "una compra completa (aunque fea) funciona" —
> añadir al carrito → checkout → pagar con banco mock → pedido `PAID`
> (y digital `DELIVERED`).

---

## 1. Bounded context: Pedidos

### Qué ES este contexto

order-ms es el **dueño de la transacción de compra**: desde que un cliente mete algo en el
carrito hasta que el pedido queda pagado (y, para digitales, entregado). Es también el
**dueño del stock** — decisión ya tomada en architecture.md: la reserva de stock es una
transacción local en `orderdb`, precisamente para que el checkout no dependa de ningún otro
micro vivo (driver: cero llamadas síncronas entre micros en el camino de compra).

| Dentro del contexto | Fuera del contexto (y dónde vive) |
|---|---|
| Carrito de compra (Redis, TTL) | Ficha y precio **vivos** de producto → **product-ms** (aquí solo réplica de lectura) |
| Pedido y su ciclo de vida completo | Identidad, credenciales y direcciones del usuario → **user-ms** (el pedido **copia** la dirección como snapshot inmutable) |
| Stock físico: existencias, reservas con TTL, reposición | Emails de confirmación y entrega digital → **notification-ms** (consume `OrderPaid`, fase 3) |
| Réplica local de producto/precio (event-carried state transfer) | Masterdata (tipos de IVA, categorías) → **catalog-ms** (aquí solo réplica del % de IVA para el desglose) |
| Snapshot de precio, nombre e IVA en cada línea de pedido | Facturación formal, cupones, transportista → fase 4 |
| **Módulo interno `payment`**: PaymentIntent, idempotencia de cobros, registro auditable, adapter del banco mock (callback asíncrono) | El banco real → externo (mock en fase 2), siempre detrás de ACL |

### La frontera interna del módulo `payment`

Decisión ya tomada (architecture.md, 2026-07, **no se reabre aquí**): pagos es **módulo,
no micro**. Este análisis la respeta y la concreta en términos de dominio:

- `payment` se comporta como un contexto vecino embebido: **se le habla por su interfaz**
  ("cobra este importe para este pedido", "devuélvelo"), nunca tocando sus datos.
- Tiene **tablas propias con prefijo `pay_`** que nadie más lee ni escribe (sección 6).
- El pedido no conoce la máquina de estados del pago; solo recibe sus **desenlaces**
  (autorizado / rechazado / devuelto). El pago no conoce líneas ni stock; solo un
  `orderId`, un importe y una referencia.
- La comunicación pago→pedido dentro del proceso es **de negocio, no de BD**: "el intento X
  del pedido Y quedó AUTHORIZED" es un hecho que el pedido consume, no un UPDATE cruzado.

### Cómo llega la dirección de envío al checkout (decisión de análisis)

El driver prohíbe llamadas síncronas **entre micros** en el checkout, así que order-ms no
puede pedirle la dirección a user-ms al crear el pedido. Opciones evaluadas:

| Opción | Veredicto |
|---|---|
| order-ms → user-ms síncrono en el checkout | ❌ Prohibida por driver |
| Réplica local de direcciones vía eventos de user-ms | ❌ Sobrecoste: user-ms no publica eventos hoy; direcciones cambian poco y las teclea el propio cliente |
| **El frontend compone: obtiene las direcciones de user-ms ANTES del checkout y la elegida viaja DENTRO del comando de crear pedido** | ✅ Elegida |

La composición en el cliente no viola el driver (es el navegador quien llama a user-ms, no
order-ms) y hace al checkout autosuficiente: el comando llega completo. order-ms valida la
dirección **sintácticamente** (campos obligatorios, formato) y la copia como **snapshot
inmutable** — si el cliente edita su dirección en user-ms mañana, el pedido de hoy no cambia.

**Campos del snapshot de dirección**: nombre del destinatario, calle y número, línea 2
(opcional), código postal, localidad, provincia, código de país, teléfono de contacto.
Un pedido 100 % digital **no lleva dirección** (nada que enviar).

[ASUNCIÓN A-4] user-ms aún no gestiona direcciones; mientras tanto el frontend permite
teclearla a mano en el checkout. El contrato del comando no cambia cuando user-ms las sume.

### Context map

```
┌────────────────────────────┐   eventos    ┌─────────────────────────────────┐
│  PRODUCTO (product-ms)     │─────────────►│  PEDIDOS (order-ms)             │
│  upstream · OHS + PL       │ Product*/    │  carrito · pedido · stock ·     │
│  arqui.product.events      │ PriceChanged │  réplica producto/precio        │
└────────────────────────────┘  (réplica)   │  ┌───────────────────────────┐  │
                                            │  │ módulo payment (frontera  │  │
┌────────────────────────────┐  ids + %IVA  │  │ interna: interfaz + tablas│  │
│  MASTERDATA (catalog-ms)   │─────────────►│  │ pay_*)        ──ACL──►    │──┼──► banco mock
│  (réplica sembrada por     │  (futuro:    │  └───────────────────────────┘  │   (callback
│   migración; ver A-3)      │  TaxRateChg) └───────────┬─────────────────────┘    asíncrono)
└────────────────────────────┘                          │ OrderPaid · OrderExpired
                                                        ▼
┌────────────────────────────┐  dirección   ┌─────────────────────────────────┐
│  USUARIOS (user-ms)        │─(vía front,  │  NOTIFICACIONES (fase 3)        │
│  el front lee direcciones; │  snapshot en │  consume OrderPaid → email +    │
│  order-ms nunca lo llama   │  el comando) │  entrega de digitales           │
└────────────────────────────┘              └─────────────────────────────────┘
```

Relaciones: order-ms es **downstream conformista** de product-ms (acepta su Published
Language de eventos tal cual — es diseño de casa, no legacy, no necesita ACL); es
**upstream** (OHS + Published Language) hacia notification-ms vía `OrderPaid`/`OrderExpired`;
y usa **ACL obligatorio** hacia el banco (sistema externo: su vocabulario no contamina el
dominio de pagos).

---

## 2. Event Storming

Cinco flujos. Convención: Comando (azul) → Agregado (amarillo) → Evento (naranja);
Policy (lila); sistemas externos (rosa).

### 2a. Ciclo del carrito

**Decisión de análisis — solo carrito autenticado en fase 2.** El checkout exige JWT sí o
sí (dirección, pago, "mis pedidos"); un carrito anónimo con fusión al login es optimización
de conversión, no requisito de "una compra completa funciona". Se aplaza a fase 3 y el
modelo no lo impide: la clave del carrito es un `cartId` que en fase 2 coincide con el
`userId` (el que el gateway propaga en `x-user-id`).

**Decisión de análisis — el carrito guarda solo `productId + cantidad`.** Ni precio ni
nombre: eso se **proyecta desde la réplica local** en cada lectura. Consecuencias de negocio:
el cliente siempre ve el precio vigente (no uno congelado al añadir), un cambio de precio o
una descatalogación se reflejan solos sin recorrer carritos, y el carrito **no fija precio**
— el snapshot se toma en el checkout, único momento con valor contractual.

```
 [Cliente]                  [order-ms · Cart (Redis)]              [réplica local]
    │                                │                                    │
    ├─ AñadirProductoAlCarrito ─────►│ valida contra réplica ────────────►│ ¿existe y es
    │                                │ LineaAñadida (interno, no bus)     │  comprable?
    ├─ CambiarCantidad ─────────────►│ CantidadCambiada (interno)         │
    ├─ QuitarLinea ─────────────────►│ LineaQuitada (interno)             │
    ├─ VaciarCarrito ───────────────►│ CarritoVaciado (interno)           │
    ├─ VerCarrito ──────────────────►│ proyección: líneas × precio vivo ──►│
    │                                │ + aviso de líneas no comprables    │
    │        POLICY: cada interacción renueva el TTL (deslizante, ~7 días)│
    │        POLICY: TTL vencido → Redis olvida la clave (sin evento:     │
    │                perder un carrito abandonado no es un hecho de       │
    │                negocio que nadie consuma en fase 2)                 │
```

Ningún evento del carrito sale al bus: es estado de sesión de compra, no hechos del negocio.

### 2b. Checkout y ciclo de vida del pedido

Respeta el diagrama de estados de architecture.md, detallando qué dispara cada transición:

```
 [Cliente]            [order-ms · Order + StockItem]                [bus]
    │                              │
    ├─ CrearPedido (checkout) ────►│ ── UNA transacción local ──
    │   (dirección snapshot +      │  1. relee carrito, valida líneas comprables
    │    clave de idempotencia)    │  2. snapshot por línea: precio, nombre, IVA
    │                              │  3. reserva stock líneas físicas (TTL ~15 min)
    │                              │  4. Order: CREATED → PENDING_PAYMENT
    │                              │  5. vacía el carrito (efecto posterior, ver §6)
    │                              │ PedidoCreado (interno) · ReservaCreada (interno)
    │                              │
    ├─ Pagar ─────────────────────►│ delega en módulo payment (flujo 2c)
    │                              │
    │   POLICY: PagoAutorizado ───►│ Order → PAID · reserva CONFIRMADA (on_hand baja)
    │                              ├── OrderPaid ────────────────────────►│ (outbox)
    │   POLICY: si el pedido es    │
    │   100 % digital ────────────►│ Order → DELIVERED (directo, misma tx)
    │                              │
    │   POLICY: PagoRechazado ────►│ rechazo definitivo → PAYMENT_FAILED +
    │   (definitivo)               │   reserva LIBERADA (terminal)
    │   (recuperable)              │ rechazo recuperable → sigue PENDING_PAYMENT,
    │                              │   la reserva se mantiene; el cliente reintenta
    │                              │   dentro de la ventana (flujo 2c)
    │                              │
    │   POLICY (timer): expires_at │
    │   vencido y no PAID ────────►│ Order → EXPIRED + reserva LIBERADA (misma tx)
    │                              ├── OrderExpired ─────────────────────►│ (outbox)
    │                              │
 [Admin]                           │
    ├─ MarcarEnviado ─────────────►│ PAID → SHIPPED   (aplazable, ver §3)
    ├─ MarcarEntregado ───────────►│ SHIPPED → DELIVERED (aplazable)
    ├─ CancelarPedido ────────────►│ PAID → CANCELLED + refund vía payment (aplazable)
```

Detalle del **timer de expiración**: la verdad es `expires_at` en Postgres (nace con el
pedido). La expiración la **declara order-ms con su propio reloj** — nunca un TTL físico de
Redis, porque la reserva y el pedido viven en `orderdb` y su liberación debe ser atómica con
la transición a `EXPIRED`. El mecanismo concreto del disparo (poller, mensaje diferido…) es
de arch21 (§7); la regla de negocio es: **un pedido que alcanza `expires_at` sin estar
`PAID` expira, libera su reserva y publica `OrderExpired`, todo en una transacción**.

Pedidos **mixtos** (físico + digital): siguen el ciclo físico (`PAID → SHIPPED → DELIVERED`);
las líneas digitales se entregan igualmente vía `OrderPaid` (notification-ms, fase 3).
`DELIVERED` directo solo aplica a pedidos 100 % digitales. [ASUNCIÓN A-7]

### 2c. Ciclo del pago (dentro del módulo `payment`)

```
 [Order]              [payment · PaymentIntent]            [banco mock (externo)]
    │                           │                                   │
    ├─ SolicitarCobro ─────────►│ PaymentIntent CREATED             │
    │  (orderId, importe,       │  clave de idempotencia única      │
    │   clave idempotencia)     │  por intento                      │
    │                           ├─ enviar cobro ──────ACL──────────►│
    │                           │ → SUBMITTED                       │ (procesa async)
    │                           │                                   │
    │                           │◄───────── callback asíncrono ─────┤
    │                           │ POLICY: callback idempotente      │
    │                           │  (mismo callback 2 veces = 1 vez) │
    │                           │                                   │
    │                           │ → AUTHORIZED ──► notifica al pedido: PagoAutorizado
    │                           │ → REJECTED   ──► notifica: PagoRechazado
    │                           │     (con código: definitivo | recuperable)
    │                           │                                   │
    │  [reintento] ────────────►│ NUEVO PaymentIntent (nunca se     │
    │  (pedido aún en           │  reutiliza uno resuelto); máx 1   │
    │   PENDING_PAYMENT)        │  intento EN CURSO por pedido      │
    │                           │                                   │
    │  POLICY: callback AUTHORIZED llega con el pedido ya EXPIRED   │
    │  ──► el intento pasa a AUTHORIZED y acto seguido se ordena    │
    │      la DEVOLUCIÓN automática (→ REFUNDED). El pedido NUNCA   │
    │      resucita: queda EXPIRED y el cliente recupera su dinero. │
    │                           │                                   │
    │  POLICY: SUBMITTED sin callback al expirar el pedido          │
    │  ──► intent → ABANDONED; si el callback llega después,        │
    │      se trata como el caso anterior (refund automático).      │
```

Máquina de estados del `PaymentIntent`:

```
CREATED → SUBMITTED → AUTHORIZED → REFUNDED   (cancelación o callback tardío)
                    → REJECTED                (terminal; código definitivo/recuperable)
                    → ABANDONED               (ventana de pago vencida sin respuesta)
```

**Reintentos**: un rechazo *recuperable* (saldo, error temporal del banco) no mueve el
pedido — sigue `PENDING_PAYMENT` y el cliente puede reintentar mientras la reserva viva;
cada reintento es un `PaymentIntent` **nuevo** con su propia clave de idempotencia. Un
rechazo *definitivo* (tarjeta inválida, fraude simulado) lleva el pedido a `PAYMENT_FAILED`
y libera la reserva. Así el diagrama de estados de architecture.md se respeta tal cual:
ambas salidas de `PENDING_PAYMENT` existen y son terminales.

Todo cambio de estado del intento y todo callback crudo quedan en el **registro auditable**
(`pay_payment_event`, sección 6): con dinero, la pregunta "¿qué pasó exactamente?" siempre
debe tener respuesta sin releer logs.

### 2d. Stock y reservas (order-ms es el dueño)

```
 [product-ms events]        [order-ms · StockItem]              [Admin/Gestor]
    │                              │                                  │
    ├─ ProductPublished ──────────►│ POLICY: si type=PHYSICAL,        │
    │  (type=PHYSICAL)             │ crear StockItem con on_hand=0    │
    │                              │ (existe pero no es comprable     │
    │                              │  hasta la primera reposición)    │
    │                              │                                  │
    │                              │◄──── RegistrarEntradaDeStock ────┤
    │                              │ on_hand += qty · StockRepuesto   │ (recepción de
    │                              │ (movimiento auditado)            │  mercancía)
    │                              │◄──── AjustarStock ───────────────┤
    │                              │ on_hand := qty · StockAjustado   │ (inventario,
    │                              │ (nunca por debajo de reservas    │  mermas)
    │                              │  activas; motivo obligatorio)    │
 [Order]                           │                                  │
    ├─ (checkout) reservar ───────►│ ReservaCreada: disponible -= qty │
    ├─ (pago OK) confirmar ───────►│ ReservaConfirmada: on_hand -= qty│
    ├─ (expira/falla) liberar ────►│ ReservaLiberada: disponible += qty
```

**Administración del stock — propuesta**: order-ms expone API de administración (rol de
gestor, mismo rol CMS) con dos operaciones: **entrada** (suma, con referencia de albarán o
motivo) y **ajuste** (fija el valor absoluto tras inventario, con motivo obligatorio). Cada
operación y cada confirmación de venta escriben en un **libro de movimientos**
(`stock_movement`): sin él, "¿por qué hay 3 unidades?" no tiene respuesta. La UI de gestión
en el CMS puede llegar después; el endpoint es lo imprescindible (sin él no hay stock > 0 y
ningún producto físico es comprable).

`disponible = on_hand − reservas ACTIVAS`. Es un cálculo, no una columna que se desvía.
Los productos digitales **no tienen StockItem**: disponibilidad infinita.

### 2e. Consumo de eventos de product-ms (réplica local)

Primer consumidor real del sistema. Contrato ya publicado: topic `arqui.product.events`,
key = `productId` (orden por agregado garantizado), envelope versionado
(`eventId` UUIDv7, `schemaVersion`, `occurredOn`, `payload`), esquemas en
[../../arqui-product-ms/contracts/](../../arqui-product-ms/contracts/).

| Evento consumido | Acción sobre la réplica | Efecto colateral |
|---|---|---|
| `ProductPublished` (v1) | Alta de fila con el snapshot completo: sku, nombre, tipo, precio, taxRateId, imagen, digitalAssetRef; `comprable = true` | Si `type=PHYSICAL`: crear `StockItem` a 0 (flujo 2d) |
| `ProductUpdated` (v1) | **Reemplaza** el snapshot entero (el contrato lo dice: reemplazar, no parchear) | — |
| `PriceChanged` (v1) | Actualiza el precio vigente de la réplica | **Jamás** repricea pedidos ni carritos ya convertidos: el precio de línea es snapshot (driver) |
| `ProductDiscontinued` (v1) | `comprable = false`, conserva la fila (los snapshots históricos siguen teniendo sentido) | Ver política de carritos abajo |

**¿Qué pasa con un producto descatalogado que está en carritos?** Decisión de análisis:
**validación perezosa, no purga**. Recorrer todos los carritos de Redis al recibir el evento
es un scan que no escala en campaña y compite con el camino crítico; en cambio el carrito ya
se proyecta contra la réplica en cada lectura. Reglas:

1. Al **ver el carrito**: la línea no comprable se muestra señalizada ("ya no disponible").
2. Al **hacer checkout**: una línea no comprable **bloquea** el checkout con mensaje de
   negocio; el cliente la quita y sigue. No se elimina en silencio: quitarle cosas del
   carrito a un cliente sin decírselo es peor que pedirle un clic.
3. Los pedidos ya creados no se tocan: su snapshot es inmutable.

**Robustez del consumidor** (drivers obligatorios): idempotencia por `eventId` contra
`processed_events` (reemitir no duplica ni re-aplica), DLQ propia para eventos venenosos
(un evento malformado no puede parar la réplica de todo el catálogo), y tolerancia de
versión (`schemaVersion` desconocida → DLQ, no crash). El orden por producto lo garantiza
el contrato (misma partición); el consumidor no necesita reordenar.

---

## 3. Casos de uso (lenguaje de negocio)

### Imprescindibles fase 2 — el camino que cierra la fase

| # | Caso de uso | Actor | Resumen |
|---|---|---|---|
| UC-01 | Añadir producto al carrito | Cliente autenticado | Valida contra réplica (existe y comprable); renueva TTL |
| UC-02 | Ver carrito | Cliente | Proyección líneas × precio vivo; señaliza no comprables |
| UC-03 | Cambiar cantidad / quitar línea | Cliente | Cantidad > 0; quitar la última línea deja carrito vacío |
| UC-04 | Vaciar carrito | Cliente | Explícito, además del vaciado automático post-checkout |
| UC-05 | Hacer checkout (crear pedido) | Cliente | La transacción central: snapshot + reserva + PENDING_PAYMENT (detalle abajo) |
| UC-06 | Pagar pedido | Cliente | Crea PaymentIntent y lo envía al banco mock |
| UC-07 | Recibir resultado del banco (callback) | Banco mock | Autorizado → PAID (+ DELIVERED si 100 % digital); rechazado → según código |
| UC-08 | Expirar pedidos vencidos | Sistema (timer) | PENDING_PAYMENT → EXPIRED + liberar reserva + OrderExpired |
| UC-09 | Consultar mis pedidos / detalle | Cliente | Lista y detalle con estado, líneas snapshot y desglose de IVA |
| UC-10 | Registrar entrada de stock | Gestor | Sin esto ningún físico es comprable: imprescindible |
| UC-11 | Mantener réplica de producto | Sistema (consumidor) | Los 4 eventos de product-ms (flujo 2e) |
| UC-12 | Reintentar pago | Cliente | Tras rechazo recuperable, dentro de la ventana; nuevo PaymentIntent |

### Detalle de los casos de uso críticos

```
CASO DE USO UC-05: Hacer checkout (crear pedido)
  Actor: Cliente autenticado
  Precondición: carrito con al menos una línea; si hay líneas físicas,
    dirección de envío incluida en la solicitud; clave de idempotencia
    generada por el cliente
  Flujo principal (UNA transacción local en orderdb):
    1. El sistema relee el carrito y valida cada línea contra la réplica:
       producto existe y es comprable
    2. Toma snapshot por línea: nombre, sku, tipo, precio unitario (PVP con
       IVA incluido — A-2 confirmada), taxRateId y % de IVA vigente
    3. Calcula totales y desglose de IVA (base = importe / (1 + %); cuota = resto)
    4. Reserva stock de las líneas físicas (disponible suficiente) con
       vencimiento = ahora + ventana de pago (~15 min)
    5. Copia la dirección como snapshot inmutable (solo si hay líneas físicas)
    6. Crea el pedido: CREATED → PENDING_PAYMENT, con expires_at
    7. Vacía el carrito (fuera de la transacción: efecto posterior)
  Flujos alternativos:
    1a. Línea no comprable (descatalogada) → rechazo con la lista de líneas
        afectadas; el carrito no se toca
    4a. Stock insuficiente en alguna línea → rechazo indicando qué línea y
        cuánto hay; NO se hace reserva parcial (todo o nada)
    *a. Reenvío con la misma clave de idempotencia → devuelve el MISMO pedido,
        no crea otro (doble clic, timeout de red)
  Postcondición: pedido en PENDING_PAYMENT con reserva activa; carrito vacío
  Evento externo: ninguno (el pedido aún no es un hecho consumible por otros)
```

```
CASO DE USO UC-07: Recibir resultado del banco (callback asíncrono)
  Actor: Banco mock (sistema externo, vía ACL del módulo payment)
  Precondición: existe un PaymentIntent SUBMITTED con esa referencia
  Flujo principal (autorizado):
    1. payment verifica idempotencia del callback (repetido → responder OK
       sin re-procesar) y lo registra crudo en el libro auditable
    2. PaymentIntent → AUTHORIZED
    3. El pedido pasa a PAID; la reserva se CONFIRMA (on_hand baja) — misma
       transacción de negocio
    4. Se escribe OrderPaid en la outbox (misma transacción que el paso 3)
    5. Si el pedido es 100 % digital → DELIVERED directo
  Flujos alternativos:
    2a. Rechazo recuperable → intent REJECTED; el pedido sigue PENDING_PAYMENT
        (el cliente puede reintentar, UC-12)
    2b. Rechazo definitivo → intent REJECTED; pedido → PAYMENT_FAILED y
        reserva LIBERADA
    3a. El pedido ya está EXPIRED (carrera con el timer) → intent AUTHORIZED
        e inmediatamente se ordena devolución automática (→ REFUNDED);
        el pedido queda EXPIRED
  Postcondición: intento resuelto y auditado; pedido coherente con el desenlace
```

```
CASO DE USO UC-08: Expirar pedidos vencidos
  Actor: Sistema (timer interno de order-ms)
  Precondición: pedido en PENDING_PAYMENT con expires_at vencido
  Flujo principal (UNA transacción por pedido):
    1. Pedido → EXPIRED
    2. Reserva → LIBERADA (el stock vuelve a estar disponible)
    3. OrderExpired a la outbox
    4. Si hay un PaymentIntent SUBMITTED en vuelo → marcarlo ABANDONED
       (si su callback llega luego autorizado, refund automático — flujo 2c)
  Postcondición: stock liberado; el cliente puede volver a comprar (carrito
    nuevo); nadie se queda con reservas zombis
```

### Pueden esperar (explícitamente fuera del mínimo de fase 2)

| Caso de uso | Por qué puede esperar | Fase sugerida |
|---|---|---|
| Cancelar pedido PAID con refund | Está en el ciclo de vida diseñado, pero no lo exige "una compra completa"; el módulo payment ya nace con REFUNDED (lo usa el callback tardío), así que el coste posterior es bajo | final de fase 2 / 3 |
| Marcar enviado / entregado (físico) | Transiciones triviales de admin; sin transportista (fase 4) son puro estado | 3 |
| Carrito anónimo + fusión al login | Optimización de conversión; checkout exige login igualmente | 3 |
| Aviso "el precio cambió desde que lo añadiste" | El carrito ya muestra precio vivo; el aviso comparativo es cosmético | 3 |
| Listado/gestión de pedidos para admin (CMS) | La consulta del cliente (UC-09) basta para demostrar la compra | 3 |
| Ajuste de stock por inventario (AjustarStock) | La entrada (UC-10) basta para la fase; el ajuste llega con la operativa real | 3 |
| Gastos de envío | Se fijan en 0 en fase 2 ([ASUNCIÓN A-2']); el modelo de totales deja hueco | 4 (transportista) |
| Cupones, facturación formal, reviews | Ya asignados a fase 4 en architecture.md | 4 |

---

## 4. Agregados e invariantes

```
CONTEXTO: Pedidos
│
├── AGGREGATE ROOT: Order
│   ├── Identidad: OrderId (UUID)
│   ├── Estado: CREATED → PENDING_PAYMENT → PAID → SHIPPED → DELIVERED
│   │           (+ EXPIRED, PAYMENT_FAILED desde PENDING_PAYMENT;
│   │            PAID → CANCELLED con refund; digital: PAID → DELIVERED directo)
│   ├── Líneas (dentro de la frontera): snapshot de sku, nombre, tipo,
│   │   precio unitario PVP, taxRateId, % IVA, cantidad, digitalAssetRef
│   ├── Value Objects: Money (EUR), ShippingAddress (snapshot), TaxBreakdown
│   ├── expires_at (ventana de pago) · clave de idempotencia del checkout
│   └── Eventos: OrderPaid, OrderExpired (al bus); PedidoCreado, etc. (internos)
│
├── AGGREGATE ROOT: StockItem (uno por producto físico)
│   ├── Identidad: productId (la del producto replicado)
│   ├── on_hand (existencias) · reservas asociadas (ACTIVE|CONFIRMED|RELEASED)
│   └── disponible = on_hand − Σ reservas ACTIVE (derivado, nunca almacenado a mano)
│
├── AGGREGATE ROOT (módulo payment): PaymentIntent
│   ├── Identidad: PaymentIntentId · clave de idempotencia única
│   ├── Estado: CREATED → SUBMITTED → AUTHORIZED|REJECTED|ABANDONED;
│   │           AUTHORIZED → REFUNDED
│   └── Registro auditable de cada transición y callback crudo
│
├── Cart — agregado de SESIÓN en Redis (decisión abajo)
│   ├── Identidad: cartId (= userId en fase 2)
│   └── Líneas: productId + cantidad (nada más); TTL deslizante
│
└── Read models (NO agregados): réplica producto/precio, réplica tipos de IVA
```

**Decisión de análisis — el carrito es un agregado persistente en Redis, pero de segunda
categoría.** Tiene identidad, frontera e invariantes propias (I-15), así que es un
agregado — no una proyección: se escribe en él. Pero es **efímero y reconstruible**: si
Redis lo pierde, el cliente lo rehace y ningún otro dato queda huérfano. Por eso no genera
eventos de negocio, no tiene outbox, no participa en transacciones con Postgres y su única
garantía es "lo que el cliente ve es lo que hay". Ningún hecho contractual (precio, reserva,
dinero) vive en el carrito.

**Cuatro agregados, cuatro fronteras transaccionales** — qué exige consistencia inmediata y
qué es eventual:

| Consistencia | Operación | Por qué |
|---|---|---|
| **Inmediata** (una tx local) | Checkout: crear Order + crear reservas de sus líneas | Sin reserva no hay pedido: un pedido PENDING_PAYMENT sin stock apartado es una promesa falsa. Es LA razón por la que stock vive en order-ms |
| **Inmediata** | Pago OK: Order→PAID + confirmar reserva + OrderPaid a outbox | El hecho "pagado" y su consecuencia sobre stock y bus son indivisibles |
| **Inmediata** | Expiración: Order→EXPIRED + liberar reserva + OrderExpired a outbox | Reserva zombi = stock invendible en campaña |
| **Eventual** | PaymentIntent ↔ Order | El pago es asíncrono por naturaleza (callback); el pedido espera en PENDING_PAYMENT. La coordinación intent→pedido cruza la frontera del módulo por interfaz — si es misma tx física o no, lo decide arch21 (§7) |
| **Eventual** | Réplica de producto ↔ product-ms | Event-carried state transfer; segundos de retraso son aceptables (I-16 protege el checkout) |
| **Eventual** | Carrito ↔ todo lo demás | Redis y Postgres nunca en la misma transacción |

### Invariantes de negocio

| # | Invariante | Alcance |
|---|---|---|
| I-1 | Un pedido tiene al menos una línea; toda línea tiene cantidad entera ≥ 1 | Siempre |
| I-2 | El precio de línea es **snapshot** del precio de la réplica en el instante del checkout; inmutable desde entonces. Ningún evento posterior (PriceChanged incluido) lo modifica | Siempre (driver del monorepo) |
| I-3 | Total del pedido = Σ (cantidad × precio unitario) de sus líneas; el desglose de IVA se calcula desde el PVP (IVA incluido, A-2): base = importe / (1 + %), cuota = importe − base, por línea | Al crear; inmutable después |
| I-4 | Moneda única EUR (A-1 confirmada); el modelo lleva moneda explícita en cada importe | Siempre |
| I-5 | Solo son válidas las transiciones del ciclo de vida diseñado; cualquier otra se rechaza (máquina de estados cerrada). EXPIRED, PAYMENT_FAILED, DELIVERED y CANCELLED son terminales | Siempre |
| I-6 | Pedido y reservas de sus líneas físicas nacen en **la misma transacción local**; si alguna línea no puede reservarse, no se crea nada (todo o nada) | Checkout |
| I-7 | disponible = on_hand − reservas ACTIVAS ≥ 0: nunca se reserva por encima del disponible, ni siquiera bajo concurrencia de campaña | Siempre |
| I-8 | Toda reserva tiene exactamente un desenlace: CONFIRMADA (el pago llegó; on_hand baja) **xor** LIBERADA (expiración o fallo definitivo). No hay reservas eternas: toda reserva ACTIVA tiene vencimiento | Siempre |
| I-9 | Las líneas digitales no generan reserva ni tocan stock; un pedido 100 % digital no lleva dirección de envío; uno con alguna línea física la exige | Checkout |
| I-10 | La transición del pedido y su efecto en stock son atómicos: PAID+confirmar, EXPIRED+liberar, PAYMENT_FAILED+liberar — y el evento saliente va a la outbox en esa misma transacción | Transiciones |
| I-11 | on_hand solo cambia por: entrada de gestor, ajuste de gestor (motivo obligatorio, nunca por debajo de reservas activas) o confirmación de reserva. Todo cambio deja movimiento auditado | Siempre |
| I-12 | Máximo un PaymentIntent EN CURSO (CREATED/SUBMITTED) por pedido; cada intento lleva clave de idempotencia única e irrepetible; un intento resuelto jamás se reutiliza (reintento = intento nuevo) | Módulo payment |
| I-13 | El callback del banco es idempotente: el mismo callback procesado N veces produce exactamente un cambio de estado y un cobro. Un callback AUTHORIZED sobre pedido no cobrable (EXPIRED) dispara devolución automática; el pedido nunca resucita | Módulo payment |
| I-14 | El checkout es idempotente por clave: reenviar el mismo comando devuelve el mismo pedido, nunca crea dos | Checkout |
| I-15 | El carrito solo referencia productos existentes en la réplica; cantidades > 0; el carrito no reserva stock ni congela precios — solo el checkout tiene valor contractual | Carrito |
| I-16 | No entra en un pedido una línea cuyo producto no sea comprable en la réplica en el momento del checkout | Checkout |
| I-17 | Como consumidor, order-ms es idempotente por eventId (processed_events): reemitir cualquier evento de product-ms no duplica réplicas, ni stock items, ni re-aplica precios | Consumidor |
| I-18 | Las tablas `pay_*` solo las toca el módulo payment; el resto del micro le habla por su interfaz. Frontera vigilada (ArchUnit, ya decidido en architecture.md) | Siempre |

---

## 5. Eventos publicados y consumidos

### Publicados por order-ms

Mismo estilo de contrato que product-ms (envelope versionado con `eventId` UUIDv7,
`eventType`, `schemaVersion`, `occurredOn`, `aggregateId`, `payload`; JSON Schema en
`arqui-order-ms/contracts/` antes de publicar — API-first aplica al bus, driver duro),
publicación **vía outbox** en la misma transacción que la transición (I-10). Propuesta:
topic propio de contexto con orden garantizado por pedido (espejo del patrón
`arqui.product.events`, key = orderId); la mecánica fina es de arch21.

| Evento | Disparador de negocio | Payload conceptual | Consumidores |
|---|---|---|---|
| **OrderPaid** | El pedido pasa a PAID (pago autorizado) | orderId, userId, fecha de pago, total (importe, moneda), desglose de IVA, y **líneas completas como snapshot**: productId, sku, nombre, tipo, cantidad, precio unitario, y digitalAssetRef en las digitales (notification-ms entrega el artefacto sin preguntar a nadie: event-carried state transfer) | notification-ms (fase 3): email de confirmación + entrega de digitales |
| **OrderExpired** | El pedido expira sin pago (timer) | orderId, userId, fecha de expiración, total, líneas mínimas (productId, sku, nombre, cantidad) | Sin consumidor en fase 2; futuro: notification-ms ("tu reserva expiró"), analítica de abandono |

Reglas de negocio del contrato:

- **OrderPaid lleva `userId`, no email** (el JWT usa `sub` UUID sin PII y el pedido no
  conoce el email). Cómo resuelve notification-ms el destinatario es diseño de fase 3 —
  anotado como decisión abierta (§7), porque puede pedir un evento de user-ms o una réplica.
- Los eventos internos (PedidoCreado, ReservaCreada, PagoAutorizado…) **no salen al bus**:
  ningún otro contexto los necesita hoy, y externalizarlos crearía acoplamiento a la
  mecánica interna del checkout. Si fase 4 pide analítica, se versiona entonces.
- Si se implementa la cancelación con refund (aplazable), nacerá `OrderCancelled` con el
  mismo patrón; se anota, no se contrata aún.

### Consumidos por order-ms (contrato ya publicado por product-ms)

Los cuatro de `arqui.product.events` v1 — acciones detalladas en el flujo 2e:

| Evento | Acción | Idempotencia / robustez |
|---|---|---|
| `ProductPublished` v1 | Alta en réplica + StockItem a 0 si físico | `processed_events` por eventId; alta repetida = no-op |
| `ProductUpdated` v1 | Reemplazo completo del snapshot | Reaplicar el mismo evento = mismo estado |
| `PriceChanged` v1 | Actualiza precio vigente de la réplica (previous/new en el payload permiten detectar anomalías) | Ídem; jamás toca pedidos (I-2) |
| `ProductDiscontinued` v1 | `comprable = false`; carritos: validación perezosa (2e) | Ídem |

DLQ propia del consumidor (evento venenoso o `schemaVersion` desconocida → DLQ + alerta,
la réplica sigue viva) y **contract test consumidor↔productor** contra los JSON Schema de
`arqui-product-ms/contracts/` (driver obligatorio: el primer par productor-consumidor real
del sistema es exactamente el caso para el que se escribió ese driver).

---

## 6. Esquema lógico — `orderdb` + Redis

Database-per-service: nadie más toca `orderdb`. Los `*` son **referencias lógicas sin FK
real** hacia datos de otros contextos (productId de product-ms, userId de user-ms,
taxRateId de catalog-ms); dentro de `orderdb` sí hay FKs reales entre tablas propias —
con una excepción deliberada en la frontera del módulo payment (ver nota †).

```
SERVICIO: order-ms → BD: orderdb (Postgres) + Redis (carrito)

  ── Pedidos ────────────────────────────────────────────────────────────────
  orders
    id (UUID, PK) · user_id* · status (CREATED|PENDING_PAYMENT|PAID|SHIPPED|
    DELIVERED|EXPIRED|PAYMENT_FAILED|CANCELLED)
    total_amount · currency ('EUR') · tax_total_amount
    idempotency_key (única por user_id: I-14)
    expires_at · created_at · paid_at · expired_at · cancelled_at (nullables)
    -- snapshot de dirección embebido (nullable en 100 % digital, I-9):
    ship_recipient · ship_street · ship_line2 · ship_postal_code · ship_city
    ship_province · ship_country · ship_phone
    version (optimistic locking)

  order_line
    id (PK) · order_id (FK → orders) · product_id* · sku · name        ← snapshot
    product_type (PHYSICAL|DIGITAL) · quantity
    unit_price_amount · unit_price_currency                            ← snapshot PVP
    tax_rate_id* · tax_rate_pct                                        ← snapshot IVA
    line_total_amount · line_tax_amount
    digital_asset_ref (nullable; solo digitales)

  ── Stock (order-ms es el dueño) ───────────────────────────────────────────
  stock_item
    product_id (PK, = id de la réplica) · on_hand (≥ 0)
    version (optimistic locking: la contención de campaña vive aquí) · updated_at

  stock_reservation
    id (PK) · order_id (FK → orders) · product_id (FK → stock_item)
    quantity · status (ACTIVE|CONFIRMED|RELEASED) · expires_at
    created_at · resolved_at (nullable)
    -- I-7: Σ ACTIVE por producto ≤ on_hand

  stock_movement                                   ← libro auditable (I-11)
    id (PK) · product_id (FK → stock_item)
    type (ENTRADA|VENTA|AJUSTE) · quantity_delta · on_hand_after
    reference (orderId | albarán | motivo) · actor (userId gestor o 'system')
    created_at

  ── Réplicas (read models; escribe solo el consumidor o la migración) ──────
  product_replica
    product_id (PK, el de product-ms) · sku · name · type (PHYSICAL|DIGITAL)
    price_amount · price_currency · tax_rate_id* · main_image_url
    digital_asset_ref (nullable) · purchasable (bool)
    discontinued_at (nullable) · last_event_at (occurredOn del último aplicado)

  md_tax_rate                                      ← % para el desglose (A-3:
    id (PK, el de catalog-ms) · name · pct · active   sembrada por migración
    updated_at                                        hasta que exista TaxRateChanged)

  ── Módulo payment (prefijo pay_; SOLO lo toca el módulo, I-18) ────────────
  pay_payment_intent
    id (UUID, PK) · order_id† · attempt_no
    amount · currency
    status (CREATED|SUBMITTED|AUTHORIZED|REJECTED|ABANDONED|REFUNDED)
    idempotency_key (única: I-12) · bank_reference
    failure_code · failure_recoverable (bool)
    created_at · submitted_at · resolved_at
    -- † referencia lógica SIN FK a orders: la frontera del módulo se trata
    --   como si fuera otro servicio; la coherencia la dan las interfaces,
    --   no un constraint que ate los esquemas

  pay_payment_event                                ← registro auditable (2c)
    id (PK) · intent_id (FK → pay_payment_intent)
    type (CREATED|SUBMITTED|CALLBACK_RECEIVED|AUTHORIZED|REJECTED|ABANDONED|
    REFUND_REQUESTED|REFUNDED)
    raw_payload (jsonb: el callback crudo del banco, tal cual llegó)
    created_at

  ── Fontanería de eventos (drivers obligatorios) ───────────────────────────
  outbox                                           ← publicación OrderPaid/Expired
    id (UUIDv7, PK, time-ordered) · aggregate_type ('Order') · aggregate_id
    event_type · event_schema_version · payload (jsonb)
    created_at · published_at (nullable)
    -- misma transacción que la transición del pedido (I-10)

  processed_events                                 ← idempotencia como consumidor
    event_id (PK) · event_type · processed_at         (eventos de product-ms; I-17)
```

**Qué vive en Redis (y solo en Redis): el carrito.**

```
  clave:  cart:{userId}                (fase 2: cartId = userId; A-1')
  valor:  líneas [{productId, quantity, addedAt}]
  TTL:    deslizante ~7 días — se renueva en cada interacción (A-6)
```

Reparto justificado: el carrito es efímero, de altísima frecuencia de escritura en campaña
y 100 % reconstruible → Redis con TTL. Todo lo contractual (pedido, dinero, stock, réplica,
outbox) exige durabilidad y transacciones → Postgres. **Nunca una transacción cruza los
dos mundos**: el checkout lee Redis, trabaja en Postgres, y el vaciado del carrito tras
crear el pedido es un efecto posterior no transaccional (si falla, el cliente ve un carrito
que ya compró; molesto, no peligroso — la idempotencia I-14 evita el pedido doble).

Notas de análisis (el DDL fino es de implementación):

- La dirección va **embebida en `orders`**, no en tabla aparte: es un snapshot inmutable
  1:1 con el pedido, sin ciclo de vida propio — una tabla separada solo añadiría un join.
- `tax_rate_pct` se copia en la línea aunque exista `md_tax_rate`: si Hacienda cambia el
  IVA mañana, los pedidos de hoy conservan el % con el que se vendieron (mismo principio
  que el precio snapshot).
- `stock_movement.on_hand_after` permite auditar sin reconstruir: cada fila cuenta la
  historia completa hasta ese punto.

---

## 7. Entrega para arch21

**Bounded context:** Pedidos — dueño de la transacción de compra: carrito (Redis, TTL),
pedido y ciclo de vida, stock y reservas (transacción local), réplica de producto/precio,
y módulo interno `payment` con frontera vigilada. La dirección llega en el comando de
checkout (composición en el front) y se copia como snapshot.

**Aggregates:** 4 — `Order` (root, líneas snapshot dentro), `StockItem` (+ reservas),
`PaymentIntent` (dentro del módulo payment, tablas `pay_*`), `Cart` (agregado de sesión en
Redis, sin eventos ni outbox). Réplicas de producto e IVA: read models, no agregados.

**Casos de uso:** 12 imprescindibles (UC-01…UC-12: carrito completo, checkout, pago con
callback asíncrono, reintento, expiración, consulta, entrada de stock, consumidor de
réplica) + 8 aplazados con fase sugerida (cancelación con refund, enviado/entregado,
carrito anónimo, admin de pedidos, ajuste de inventario, gastos de envío…).

**Invariantes:** I-1…I-18, con la frontera de consistencia explícita: inmediata para
pedido+reserva y transición+stock+outbox; eventual para pago↔pedido, réplica y carrito.

**Eventos publicados:** `OrderPaid` (snapshot completo de líneas con digitalAssetRef, para
que notification-ms entregue sin preguntar), `OrderExpired`. Outbox, envelope versionado y
contrato JSON Schema en `contracts/` antes de publicar — espejo del patrón de product-ms.

**Eventos consumidos:** los 4 de `arqui.product.events` v1 (primer consumidor real del
sistema): alta/actualización/repricing/descatalogado de la réplica, StockItem a 0 al
publicarse un físico, idempotencia por `processed_events`, DLQ, validación perezosa de
carritos con descatalogados.

**Esquema lógico:** 11 tablas en `orderdb` (2 de pedido, 3 de stock, 2 réplicas, 2 del
módulo payment con prefijo `pay_`, outbox, processed_events) + carrito en Redis con TTL
deslizante.

**Decisiones pendientes para arch21 (criterio arquitectónico, no de negocio):**

1. **Mecanismo del timer de expiración** (UC-08): poller sobre `expires_at` en Postgres vs
   mensajes diferidos vs keyspace notifications. La regla de negocio ya está fijada
   (Postgres manda, transición atómica); falta el disparador y su comportamiento con
   múltiples instancias.
2. **Transaccionalidad en la frontera order↔payment**: el módulo se trata como micro
   lógico, pero comparte proceso y BD. ¿La notificación intent→pedido va en la misma
   transacción física (simple, acopla) o como evento in-process con entrega garantizada
   (más limpio, más piezas)? Trade-off puro de arquitectura.
3. **Diseño del topic de order-ms**: nombre (`arqui.order.events` propuesto), key
   (= orderId), particionado y versionado de contratos — espejo de product-ms, pero
   conviene fijarlo antes del primer JSON Schema.
4. **Mecanismo concreto de la clave de idempotencia del checkout** (I-14): generación en
   cliente, ventana de retención, respuesta al duplicado (200 con el mismo pedido vs 409).
5. **Concurrencia de reservas en campaña** (I-7): bloqueo optimista con reintento vs
   `SELECT … FOR UPDATE` sobre `stock_item` — miles de pedidos/hora sobre pocos productos
   calientes es exactamente el driver de escala.
6. **Multi-módulo vs single module**: 12 casos de uso, máquina de estados real, módulo
   payment con frontera ArchUnit — todo apunta a multi-módulo (architecture.md ya lo
   anticipa), pero la recomendación formal es de la skill `decision-tree`.
7. **Cómo resolverá notification-ms el email del comprador** (fase 3, pero condiciona el
   contrato de `OrderPaid` HOY): ¿réplica de usuarios vía eventos de user-ms, o consulta
   fuera del camino crítico? Si la respuesta exige email en el evento, mejor saberlo antes
   de congelar el schema v1.

**Decisiones de negocio pendientes (para el PO, no para arch21):**

- Ventana de pago de 15 min: ¿se comunica al cliente con cuenta atrás? ¿Es la misma para
  campaña y para día normal?
- Política de reintento de pago: ¿número máximo de intentos por pedido antes de forzar
  PAYMENT_FAILED?
- Al bloquear un checkout por línea descatalogada, ¿se ofrece "quitar y continuar" en un
  clic? (UX, pero cambia el contrato del error).

## 8. Registro de asunciones

| # | Asunción | Impacto si cambia |
|---|---|---|
| A-1 | **Solo EUR** — ✅ confirmada por el PO (2026-07-07, análisis de product-ms) | Bajo: Money lleva moneda explícita en todo el modelo |
| A-2 | **Precio = PVP con IVA incluido**; desglose calculado hacia atrás con `tax_rate_pct` — ✅ confirmada por el PO (2026-07-07) | Medio: si fuera base imponible cambia el cálculo de totales y el payload de OrderPaid |
| A-1' | Solo carrito autenticado en fase 2 (`cartId = userId`); anónimo + fusión al login en fase 3 | Bajo: la clave del carrito ya es `cartId`, solo cambia su origen |
| A-2' | Gastos de envío = 0 en fase 2 (transportista es fase 4); el total deja hueco para el concepto | Bajo: columna + concepto en totales, evento versionado |
| A-3 | Los eventos `TaxRateChanged` de catalog-ms no existen aún: `md_tax_rate` se siembra por migración (misma A-3/A-4 de product-ms); el consumidor tomará el relevo sin cambiar el modelo | Nulo en el modelo: solo la carga inicial |
| A-4 | user-ms no gestiona direcciones todavía; el front la teclea en el checkout. El contrato del comando (dirección embebida) no cambia cuando user-ms las sume | Nulo: mismo comando |
| A-5 | El banco mock autoriza y captura en un solo paso (no hay auth/capture separada); AUTHORIZED = cobrado | Medio: separar auth/capture añadiría estados al PaymentIntent, no toca al pedido |
| A-6 | TTL: ventana de pago ~15 min (fijada en architecture.md, configurable); carrito ~7 días deslizante | Bajo: parámetros de configuración |
| A-7 | Pedido mixto (físico+digital) sigue el ciclo físico; DELIVERED directo solo si 100 % digital; las líneas digitales se entregan igualmente con OrderPaid | Medio: estado por línea sería un cambio de forma del agregado (fase 4 si hace falta) |
| A-8 | `OrderPaid` lleva `userId` sin PII (ni email); la resolución del destinatario es diseño de fase 3 (decisión abierta 7 para arch21) | Medio: añadir email al evento tocaría contrato y privacidad |
| A-9 | El stock nace a 0 al consumir `ProductPublished` de un físico; sin reposición del gestor (UC-10) el producto no es comprable — es el comportamiento deseado, no un bug | Nulo: es la política elegida |
| A-10 | Rechazos del banco clasificados en recuperable/definitivo por el código del mock; el mapeo exacto lo define el ACL | Bajo: solo cambia la tabla de mapeo del adapter |

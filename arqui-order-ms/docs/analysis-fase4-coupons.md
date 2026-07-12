# Análisis de negocio y dominio — Cupones (fase 4, primer incremento)

> **Entrada para arch21.** Análisis de dominio sin decisiones técnicas de implementación.
> Extiende [analysis.md](analysis.md) (fase 2): no lo reescribe — los invariantes I-1…I-18,
> los agregados y el esquema existentes siguen vigentes; aquí solo se añade lo nuevo.
>
> Decisión de arquitectura ya tomada con el PO (2026-07-11, este hilo): **Promociones es un
> subdominio propio DENTRO de order-ms**, con frontera vigilada estilo `payment` — no un
> microservicio. Razón: el canje del cupón debe ser atómico con la creación del pedido
> (misma transacción en `orderdb`) y el driver "cero llamadas síncronas en el checkout"
> prohíbe resolverlo por REST. Este análisis la respeta y la concreta.
>
> **Criterio de hecho del incremento**: "una compra en vivo con cupón" — el gestor crea un
> cupón en el CMS, el cliente lo aplica en el carrito, paga el total con descuento, y el
> email de confirmación muestra el descuento.

---

## 1. El subdominio Promociones y su frontera

### Qué ES en esta v1

Un **cupón** es un código promocional que un gestor crea y un cliente canjea en el checkout
para obtener un descuento sobre el total de su pedido. En v1:

| Dentro (v1) | Fuera (explícitamente aplazado) |
|---|---|
| Cupón de código único, creado por gestor | Generación masiva de códigos de un solo uso (campañas de email) |
| Descuento **porcentual** o de **importe fijo** sobre el total del carrito | Descuentos por producto, categoría o línea; 2x1; envío gratis (no hay gastos de envío aún, A-2') |
| Ventana de validez, límite global de usos, un uso por cliente, mínimo de compra | Combinación de cupones (v1: máximo uno por pedido) |
| Activar/desactivar (kill switch del gestor) | Reglas de elegibilidad por cliente (primer pedido, segmentos) |
| Canje atómico con el pedido; liberación si el pedido muere sin pagar | Puntos, fidelización, tarjetas regalo (dinero almacenado = otro dominio) |

### La frontera interna del módulo `promotion`

Espejo deliberado de la frontera de `payment` (analysis.md §1, I-18):

- `promotion` es dueño del **catálogo de cupones y del registro de canjes**. Tablas propias
  con prefijo `promo_` que nadie más lee ni escribe.
- El checkout le habla por su interfaz de negocio: *"valida y canjea este código para este
  cliente y este total"* → responde con el **descuento aplicado** (un snapshot: código,
  tipo, valor, importe descontado) o con un **rechazo con motivo de negocio** (caducado,
  agotado, ya usado por ti, mínimo no alcanzado, no existe).
- El pedido **no conoce** las reglas de validez del cupón; solo lleva el snapshot del
  descuento que resultó. El cupón **no conoce** líneas ni estados del pedido; solo registra
  canjes y sus desenlaces.
- Diferencia honesta con `payment`: el ciclo de vida del canje SÍ sigue al del pedido
  (confirmar al pagar, liberar al expirar). Esa coordinación cruza la frontera **por
  interfaz** ("el canje del pedido X quedó confirmado/liberado"), igual que
  pago→pedido cruza por `HandlePaymentOutcomeUseCase`.

```
┌──────────────────────── order-ms ────────────────────────────┐
│                                                              │
│  checkout ──"valida y canjea"──►┌──────────────────────────┐ │
│     │      ◄──DiscountApplied───│  módulo promotion        │ │
│     ▼                           │  (frontera interna:      │ │
│  Order (snapshot descuento)     │   interfaz + tablas      │ │
│     │                           │   promo_*)               │ │
│  pago OK / expira ─"confirma/──►│  Coupon · CouponRedemption│ │
│                     libera"     └────────────▲─────────────┘ │
│                                              │ CRUD (gestor) │
└──────────────────────────────────────────────┼───────────────┘
                                          CMS (rol gestor)
```

---

## 2. Event Storming

### 2a. Ciclo de vida del cupón (gestor)

```
 [Gestor (CMS)]              [promotion · Coupon]
    │                              │
    ├─ CrearCupón ────────────────►│ valida: código único, tipo y valor coherentes
    │   (código, tipo, valor,      │ (I-21: FIJO exige mínimo de compra > valor;
    │    ventana, límites, mínimo) │  PORCENTAJE entre 1 y 90)
    │                              │ CupónCreado (interno, no bus)
    ├─ DesactivarCupón ───────────►│ activo = false — kill switch inmediato:
    │                              │ deja de canjearse YA; los pedidos que ya lo
    │                              │ canjearon no se tocan (snapshot, I-23)
    ├─ ListarCupones ─────────────►│ proyección con usos consumidos/restantes
```

**Decisión de análisis — los cupones no se editan, se sustituyen.** Editar el valor de un
cupón vivo ("era 10 %, ahora 15 %") crea ambigüedad de auditoría (¿con qué regla se canjeó
el pedido de las 12:03?). v1: un cupón se crea, se desactiva, y punto. ¿Te equivocaste?
Desactiva y crea otro. Esto elimina toda una clase de bugs y discusiones a coste cero.

### 2b. Aplicar cupón al carrito (cliente) — anotación sin valor contractual

**Decisión de análisis — el cupón se ANOTA en el carrito, se CANJEA en el checkout.**
Espejo exacto del principio del carrito existente (I-15: "el carrito no reserva stock ni
congela precios — solo el checkout tiene valor contractual"). Aplicar un cupón en el
carrito NO consume un uso: valida y anota el código junto a las líneas en Redis, y la
proyección del carrito muestra el descuento estimado. El canje real —el que compite por
los usos limitados— ocurre solo en el checkout.

```
 [Cliente]                [order-ms · Cart (Redis)]         [promotion (lectura)]
    │                              │                                │
    ├─ AplicarCupón(código) ──────►│ ¿código válido HOY para        │
    │                              │  este carrito y cliente? ─────►│ existe · activo ·
    │                              │                                │ en ventana · usos
    │                              │  sí → anota código en carrito  │ restantes · no usado
    │                              │  no → rechazo con motivo       │ por este cliente ·
    │                              │       (el carrito no se toca)  │ mínimo alcanzado
    ├─ QuitarCupón ───────────────►│ borra la anotación             │
    ├─ VerCarrito ────────────────►│ proyección: líneas × precio    │
    │                              │ vivo + descuento estimado ────►│ revalida (perezoso)
    │                              │ si el cupón ya no vale:        │
    │                              │ señalizado "ya no aplicable",  │
    │                              │ NO se borra en silencio        │
```

Consecuencias (las mismas tres del carrito de fase 2, aplicadas al cupón):

1. El cliente ve el descuento **vigente**, no uno congelado al aplicar: si el cupón se
   agota o caduca entre la anotación y el checkout, la proyección lo señaliza.
2. Validación **perezosa**: desactivar un cupón no recorre carritos de Redis; el carrito
   ya se proyecta contra datos locales en cada lectura.
3. En el **checkout**, un cupón anotado que ya no es válido **bloquea** con mensaje de
   negocio (motivo concreto); el cliente lo quita y sigue. No se ignora en silencio:
   cobrar de más sin avisar es peor que pedir un clic — misma filosofía que las líneas
   descatalogadas (analysis.md §2e).

### 2c. Checkout con cupón — extensión de UC-05 (la transacción central)

```
 [Cliente]            [order-ms · Order + StockItem + promotion]
    │                              │
    ├─ CrearPedido (checkout) ────►│ ── UNA transacción local (extiende UC-05) ──
    │                              │  1-2. relee carrito + snapshot líneas (igual)
    │                              │  2b. si hay cupón anotado: valida COMPLETO
    │                              │      (activo, ventana, usos, este cliente,
    │                              │       mínimo sobre el total bruto)
    │                              │  2c. calcula el descuento y lo PRORRATEA
    │                              │      entre líneas (proporcional al importe;
    │                              │      el desglose de IVA sale de importes netos)
    │                              │  2d. CANJEA: CouponRedemption PENDIENTE
    │                              │      (compite por usos limitados AQUÍ, I-20)
    │                              │  3. desglose IVA sobre netos · 4. reserva stock
    │                              │  5-6. snapshot dirección + descuento; pedido
    │                              │      PENDING_PAYMENT con total NETO
    │                              │ PedidoCreado · CupónCanjeado (internos)
    │                              │
    │  POLICY: PagoAutorizado ────►│ canje PENDIENTE → CONFIRMADO (misma tx que
    │                              │  PAID + confirmar reserva + outbox)
    │  POLICY: expira / rechazo ──►│ canje PENDIENTE → LIBERADO (misma tx que
    │  definitivo                  │  EXPIRED/PAYMENT_FAILED + liberar reserva)
    │                              │  → el cliente puede volver a usar el cupón
```

**El canje es una reserva.** Mismo patrón que el stock (I-8): todo canje PENDIENTE tiene
exactamente un desenlace — CONFIRMADO (el pago llegó) xor LIBERADO (el pedido murió sin
pagar). Los usos disponibles de un cupón descuentan los canjes PENDIENTES **y** los
CONFIRMADOS: un cupón de 100 usos con 100 pedidos en pago no puede canjearse el 101º,
aunque ninguno haya pagado aún (exactamente como `disponible = on_hand − reservas ACTIVAS`).

### 2d. El descuento y el IVA — regla de negocio, no detalle técnico

El descuento **reduce la base imponible**, no es un regalo post-impuestos: en España un
descuento comercial minora la base del IVA (art. 78.Tres.2º LIVA). Con precios PVP
(IVA incluido, A-2) la regla es:

1. El descuento se calcula sobre el **total bruto** del carrito (Σ líneas a PVP).
2. Se **prorratea entre las líneas proporcionalmente a su importe** (con corrección de
   redondeo: los céntimos de resto van a la línea de mayor importe, para que la suma cuadre
   exacta).
3. El desglose de IVA se calcula **desde los importes netos** con la mecánica existente
   (base = neto / (1 + %); cuota = resto) — así un carrito con IVA 21 % y 10 % reparte el
   descuento con justicia fiscal y la futura factura (siguiente incremento de fase 4)
   cuadra sin retocar nada.

Ejemplo: carrito 100 € (línea A 90 € al 21 %, línea B 10 € al 10 %), cupón 10 %:
descuento 10 € → A paga 81 €, B paga 9 €; el desglose sale de 81 y 9, no de 90 y 10.

### 2e. Casos borde que este modelo elimina por construcción

| Caso borde | Cómo se elimina |
|---|---|
| Pedido a 0 € (¿pasa por el banco?, ¿PAID sin cobro?) | **No existe en v1**: un cupón FIJO exige mínimo de compra estrictamente mayor que su valor (se valida al CREAR el cupón), y PORCENTAJE se limita a 1–90 %. El total neto siempre es > 0 |
| "Quedan 2 usos" visto por 5 checkouts a la vez | El canje compite dentro de la transacción del checkout (I-20); los perdedores reciben rechazo de negocio "cupón agotado" |
| Cupón desactivado con pedidos en vuelo | Los canjes PENDIENTES siguen su curso (el trato ya estaba hecho); solo se impiden canjes NUEVOS |
| Reenvío del checkout (doble clic) | La idempotencia existente (I-14) devuelve el mismo pedido: no canjea dos veces |
| El cupón caduca entre anotarlo y el checkout | La validación completa se repite en el checkout: bloqueo con motivo, el cliente decide |

---

## 3. Casos de uso nuevos (lenguaje de negocio)

Numeración continúa la de analysis.md (UC-01…UC-12).

| # | Caso de uso | Actor | Resumen |
|---|---|---|---|
| UC-13 | Crear cupón | Gestor (CMS) | Código único, tipo (PORCENTAJE 1–90 / FIJO), ventana, límite global de usos (opcional = ilimitado), mínimo de compra (obligatorio si FIJO, > valor) |
| UC-14 | Desactivar cupón | Gestor | Kill switch; no toca pedidos ni canjes existentes |
| UC-15 | Listar cupones | Gestor | Con usos consumidos / restantes |
| UC-16 | Aplicar cupón al carrito | Cliente | Valida hoy, anota en Redis; rechazo con motivo concreto |
| UC-17 | Quitar cupón del carrito | Cliente | Borra la anotación |
| UC-18 | Canjear en checkout | Sistema (dentro de UC-05) | Validación completa + canje PENDIENTE + prorrateo, en LA transacción |
| UC-19 | Resolver canje | Sistema (dentro de UC-07/UC-08) | PAID → CONFIRMADO; EXPIRED/PAYMENT_FAILED → LIBERADO |

Extensiones de casos existentes: UC-02 (ver carrito: proyecta descuento estimado y
señaliza cupón no aplicable), UC-05 (checkout: pasos 2b–2d), UC-07/UC-08 (desenlaces del
canje), UC-09 (detalle de pedido: muestra el descuento snapshot).

### Detalle del caso crítico

```
CASO DE USO UC-18: Canjear cupón en el checkout (dentro de UC-05)
  Actor: Sistema (el cliente disparó CrearPedido con cupón anotado en el carrito)
  Precondición: carrito con cupón anotado
  Flujo principal (dentro de LA transacción de UC-05, entre validar líneas y
    reservar stock):
    1. Carga el cupón por código
    2. Valida: activo · dentro de [validez desde, hasta] · usos restantes > 0
       (contando PENDIENTES + CONFIRMADOS) · este cliente no lo ha usado
       (ni PENDIENTE ni CONFIRMADO) · total bruto ≥ mínimo de compra
    3. Calcula el importe del descuento (PORCENTAJE: total × %; FIJO: el valor)
       y lo prorratea entre líneas proporcionalmente (resto de redondeo a la
       línea mayor)
    4. Registra el canje PENDIENTE (cupón, cliente, pedido, importe descontado)
    5. El pedido lleva snapshot del descuento: código, tipo, valor nominal,
       importe descontado — inmutable desde aquí (I-23)
  Flujos alternativos:
    2a. Cualquier validación falla → el CHECKOUT ENTERO se rechaza con el motivo
        de negocio (cupón caducado / agotado / ya usado / mínimo no alcanzado /
        desactivado / no existe); ni pedido ni reserva ni canje (todo o nada,
        coherente con I-6). El carrito no se toca: el cliente quita el cupón
        o corrige, y reintenta
  Postcondición: pedido PENDING_PAYMENT con total neto y canje PENDIENTE
```

---

## 4. Agregados e invariantes nuevos

```
CONTEXTO: Pedidos — módulo promotion (frontera vigilada, espejo de payment)
│
├── AGGREGATE ROOT: Coupon
│   ├── Identidad: CouponId (UUID) · código único (natural key de negocio)
│   ├── Tipo de descuento: PORCENTAJE (1–90) | FIJO (importe EUR > 0)
│   ├── Ventana [desde, hasta] · límite global de usos (opcional) ·
│   │   mínimo de compra (obligatorio y > valor si FIJO) · activo (bool)
│   └── Regla: inmutable salvo `activo` (los cupones no se editan, §2a)
│
├── AGGREGATE ROOT: CouponRedemption (el canje — espejo de la reserva de stock)
│   ├── Identidad: RedemptionId · refs lógicas: couponId, orderId, userId
│   ├── Estado: PENDIENTE → CONFIRMADO | LIBERADO (terminales)
│   └── Importe descontado (auditoría: cuánto costó esta promoción)
│
└── Order (EXISTENTE — crece, no cambia de forma):
    └── snapshot opcional de descuento: código, tipo, valor nominal,
        importe descontado; total = bruto − descuento
```

`CouponRedemption` es agregado propio y no parte de `Coupon` por la misma razón que la
reserva no vive dentro de un agregado "Stock global": el cupón es el **catálogo** (baja
escritura, lo toca el gestor) y el canje es el **registro transaccional caliente** (compite
en campaña). La regla de usos disponibles cruza los dos — es exactamente I-7 otra vez, y
se protege igual (lo concreta arch21, decisión pendiente 2).

### Invariantes nuevos

| # | Invariante | Alcance |
|---|---|---|
| I-19 | Canje y pedido nacen en la misma transacción local: si el cupón no puede canjearse, no se crea nada; si el pedido no puede crearse, no se canjea nada | Checkout |
| I-20 | Usos activos de un cupón (PENDIENTES + CONFIRMADOS) ≤ límite global, incluso bajo concurrencia de campaña; un cliente tiene como máximo UN canje activo por cupón | Siempre |
| I-21 | Un cupón FIJO exige mínimo de compra > su valor; PORCENTAJE ∈ [1, 90]. Consecuencia: el total neto de un pedido es siempre > 0 | Al crear cupón |
| I-22 | Todo canje PENDIENTE tiene exactamente un desenlace, atómico con la transición del pedido: CONFIRMADO (con PAID) xor LIBERADO (con EXPIRED/PAYMENT_FAILED). No hay canjes eternos | Transiciones |
| I-23 | El descuento del pedido es snapshot (código, tipo, valor, importe): desactivar o agotar el cupón después no toca pedidos existentes. total = Σ líneas − descuento; el desglose de IVA se calcula desde importes netos de descuento, prorrateado por línea | Al crear; inmutable |
| I-24 | Máximo un cupón por pedido (v1) | Checkout |
| I-25 | Las tablas `promo_*` solo las toca el módulo promotion; el resto del micro le habla por su interfaz. Frontera vigilada por ArchUnit — espejo de I-18 | Siempre |

---

## 5. Impacto en eventos publicados

El hecho "el pedido quedó pagado" ahora incluye, si hubo cupón, **cuánto se descontó y por
qué código**: notification-ms debe poder explicar el total del email ("Subtotal 100 €,
cupón VERANO10 −10 €, Total 90 €") sin preguntar a nadie (event-carried state transfer,
mismo principio de siempre).

- **`OrderPaid` evoluciona**: bloque `discount` **opcional** (código, tipo, valor nominal,
  importe descontado). `total`, `taxTotal` y `taxBreakdown` ya viajan netos sin cambiar de
  forma. Sin cupón, el bloque no aparece y el mensaje es indistinguible del actual.
- La mecánica de versionado (¿v2 del schema o v1 ampliado?) es de arch21 — con la
  restricción real de que el consumer de notification-ms valida contra el JSON Schema con
  `additionalProperties: false`: **un campo nuevo NO es compatible hacia atrás en este
  contrato**. Decisión pendiente 1 (§7).
- `OrderExpired` no cambia: a nadie le importa el descuento de un pedido que murió.
- Los hechos del cupón (creado, canjeado, liberado) son **internos**: ningún otro contexto
  los necesita hoy. Si el siguiente incremento (facturación) los pide, se contratará
  entonces — misma regla que fase 2.

## 6. Esquema lógico — lo que se añade a `orderdb`

```
  ── Módulo promotion (prefijo promo_; SOLO lo toca el módulo, I-25) ────────
  promo_coupon
    id (UUID, PK) · code (única, natural key) · discount_type (PERCENT|FIXED)
    discount_value (pct 1–90 | importe EUR) · min_order_amount (nullable;
    obligatorio y > valor si FIXED: I-21)
    valid_from · valid_until · max_redemptions (nullable = ilimitado)
    active (bool) · created_at · created_by (userId gestor)

  promo_redemption                       ← espejo de stock_reservation
    id (PK) · coupon_id (FK → promo_coupon) · order_id† · user_id*
    discount_amount · status (PENDING|CONFIRMED|RELEASED)
    created_at · resolved_at (nullable)
    -- † referencia lógica SIN FK a orders: misma regla que pay_payment_intent
    --   (la frontera del módulo se trata como si fuera otro servicio)
    -- I-20: canjes activos por cupón ≤ max_redemptions; 1 activo por (coupon,user)

  ── orders (EXISTENTE — columnas nuevas, todas nullables) ──────────────────
  orders + discount_code · discount_type · discount_value · discount_amount
    -- snapshot I-23; NULL = pedido sin cupón. total_amount pasa a ser NETO
  order_line + line_discount_amount (nullable)
    -- prorrateo por línea (§2d): line_total − line_discount = neto que
    --   alimenta el desglose de IVA y la futura factura

  ── Redis (carrito EXISTENTE — un campo más) ───────────────────────────────
  cart:{userId} + couponCode (nullable) — anotación sin valor contractual (§2b)
```

---

## 7. Entrega para arch21

**Módulo `promotion`**: subdominio con frontera vigilada, espejo estructural de `payment`
(subpaquete en domain/application + ArchUnit + tablas `promo_*`; si merece submódulo Maven
propio en infrastructure como se hizo con payment, lo decide arch21). Dos agregados:
`Coupon` (catálogo, casi inmutable) y `CouponRedemption` (transaccional, máquina de
estados de 3 estados, espejo de la reserva).

**Casos de uso**: UC-13…UC-19 (3 de gestor, 2 de cliente sobre el carrito, 2 de sistema
dentro de transacciones existentes) + 4 extensiones (UC-02, UC-05, UC-07/08, UC-09).

**Invariantes**: I-19…I-25. Los críticos: canje atómico con el checkout (I-19), usos bajo
concurrencia (I-20 — es I-7 otra vez), snapshot inmutable con IVA desde netos (I-23).

**Decisiones pendientes para arch21:**

1. **Evolución del contrato `OrderPaid`**: bloque `discount` opcional rompe la validación
   estricta del consumer (additionalProperties: false). ¿Schema v2 + consumer tolera v1 y
   v2, o v1.1 relajando el contrato? Ambos micros son de casa y el topic tiene 4 eventos
   históricos — pero el patrón que se elija sienta precedente para el monorepo.
2. **Concurrencia de canjes** (I-20): ¿contador `redeemed_count` con optimistic locking en
   `promo_coupon` (espejo de `stock_item.version`), o COUNT sobre canjes activos con
   constraint/índice parcial? El cupón de campaña es el registro caliente por excelencia
   (miles de checkouts, UN cupón — peor que el stock, que reparte entre productos).
3. **Dónde encaja la validación de carrito** (UC-16): el módulo promotion expone una
   consulta de validación sin efectos ("¿valdría este cupón para este total y cliente?")
   que usan tanto la anotación como la proyección del carrito. Interfaz y ubicación, de
   arch21.
4. **Prorrateo con redondeo** (§2d): la regla de negocio está fijada (proporcional al
   importe, resto a la línea mayor, netos alimentan el desglose); el algoritmo exacto y
   sus tests de propiedad (Σ line_discount = discount_amount SIEMPRE) son de diseño.
5. **API de administración**: endpoints de gestor en la API existente de order-ms
   (rol gestor, mismo patrón que stock UC-10). El olor "pedidos gestiona cupones" se
   asume consciente y documentado (decisión PO 2026-07-11); si promotion crece, la
   frontera ya permite extraerlo.

**Decisiones de negocio pendientes (PO) — asunciones mientras tanto:**

| # | Asunción | Impacto si cambia |
|---|---|---|
| F4-A1 | Descuento sobre el TOTAL del carrito; tipos PORCENTAJE (1–90) y FIJO. Sin descuentos por producto/categoría en v1 | Medio: por-línea cambia el prorrateo (pasaría a ser directo) y el modelo del cupón |
| F4-A2 | Máximo UN cupón por pedido; UN uso por cliente y cupón (no configurable en v1) | Bajo: `max_per_user` es una columna y una condición más en I-20 |
| F4-A3 | FIJO exige mínimo de compra > valor; no existen pedidos a 0 € (I-21) | Medio: total 0 exigiría flujo de pago que salte el banco (PAID sin PaymentIntent) |
| F4-A4 | El descuento minora la base imponible, prorrateado proporcionalmente entre líneas (§2d) | Alto si Hacienda opina distinto: toca totales, evento y futura factura |
| F4-A5 | El canje se LIBERA si el pedido expira o el pago falla definitivamente: el cliente recupera su cupón | Bajo: política de negocio pura; CONFIRMED-al-canjear sería más simple pero antipático |
| F4-A6 | El cupón aplica a todo el catálogo, sin exclusiones | Medio: exclusiones piden reglas de elegibilidad por línea |
| F4-A7 | Los cupones no se editan: crear + desactivar (§2a) | Bajo: editar exigiría versionado del cupón para auditoría |

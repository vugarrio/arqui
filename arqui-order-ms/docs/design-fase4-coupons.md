# Diseño técnico — Cupones (fase 4, primer incremento)

> **arch21.** Diseño sobre [analysis-fase4-coupons.md](analysis-fase4-coupons.md); extiende
> [design.md](design.md) (fase 2) sin reabrir sus decisiones. Invariantes nuevos I-19…I-25.
>
> Regla de lectura: lo que no se menciona aquí **no cambia** (outbox, consumer, poller,
> idempotencia del checkout, seguridad, Redis).

---

## 1. Estructura: paquete vigilado en domain/application + submódulo en infrastructure

Espejo exacto de la frontera de `payment` (design.md §1.2, y decisión PO 2026-07-11 de
alinear infrastructure en submódulos):

```
com.arqui.order.domain.promotion/        ← Coupon, CouponRedemption, DiscountType,
                                            RedemptionState, CouponRejection
com.arqui.order.application.promotion/   ← usecases (Validate/Redeem/Resolve/admin) + commands
com.arqui.order.application.port.out.promotion/ ← CouponRepository, CouponRedemptionRepository
arqui-order-ms-infrastructure-promotion/ ← adapter Spring Data JDBC de las tablas promo_*
```

- Los controllers (admin de cupones y cupón del carrito) van en `-rest` implementando
  interfaces generadas de `-api` (API-first, como todo lo demás). La frontera I-25 protege
  **modelo y tablas**, no los DTOs de transporte.
- El campo `couponCode` del carrito es una propiedad más del `Cart` (domain.cart) — la
  anotación es estado de sesión, NO es modelo de promotion (analysis §2b). El adapter
  `-cart` (Redis) solo añade el campo a su documento.

**Reglas ArchUnit nuevas (espejo de I-18):**

```java
// I-25: el modelo de promotion solo lo toca el propio módulo.
noClasses().that().resideOutsideOfPackages("..promotion..")
    .should().dependOnClassesThat().resideInAPackage("..domain.promotion..");

// El cupón no conoce pedidos, líneas, stock ni pagos: solo shared (Money, OrderId, UserId).
noClasses().that().resideInAPackage("..domain.promotion..")
    .should().dependOnClassesThat().resideInAnyPackage(
        "..domain.order..", "..domain.stock..", "..domain.cart..", "..domain.payment..");
```

La comunicación cruza la frontera **solo por ports in** (§4): checkout→promotion por
`RedeemCouponUseCase`, desenlaces por `ResolveCouponRedemptionUseCase` — el mismo par de
direcciones que order↔payment.

## 2. Diseño del dominio

### 2.1 Agregado `Coupon` — catálogo, casi inmutable

| Elemento | Forma | Por qué |
|---|---|---|
| `Coupon` | clase con factoría `create(...)` + `reconstitute` | root con UNA mutación legal (`deactivate()`); clase, no record, por coherencia de reconstitución con los demás roots |
| `DiscountType` | **sealed interface**: `Percent(int pct)` \| `FixedAmount(Money value)` | los dos tipos llevan datos distintos y el cálculo se resuelve con `switch` exhaustivo — exactamente el caso para el que sealed existe |
| `CouponRejection` | **sealed interface**: `NotFound`, `Inactive`, `NotYetValid`, `Expired`, `Exhausted`, `AlreadyUsedByUser`, `MinimumNotReached(Money minimum)` | el motivo de rechazo es parte del contrato de negocio (la web muestra mensajes distintos); un enum plano no llevaría el mínimo |
| `CouponRedemption` | clase con `redeem(...)` + `reconstitute`; `RedemptionState` sealed: `Pending` → `Confirmed(at)` xor `Released(at)` | espejo literal de `ReservationState` (I-22 = I-8 otra vez) |
| `CouponId`, `RedemptionId` | records UUID v7 | como el resto |

- `create(...)` valida I-21 en el compact del tipo y en la factoría: `Percent` ∈ [1, 90];
  `FixedAmount` > 0 **y** `minOrderAmount > value` obligatorio. Código normalizado a
  MAYÚSCULAS (trim); ventana `validFrom < validUntil`.
- `Coupon.quote(Money grossTotal, long activeRedemptions, boolean userAlreadyRedeemed, Instant now)`
  → `Quote` xor `CouponRejection`: TODA la validación de canje en un solo método de dominio
  puro (activo, ventana, agotado, ya usado, mínimo). La usan idénticamente la consulta sin
  efectos (carrito) y el canje real (checkout): **una regla, un sitio** — la diferencia
  entre ambos caminos es solo si después se persiste el canje.
- `deactivate()` idempotente (desactivar dos veces = no-op). No hay `activate()`: revivir
  cupones muertos es la puerta de atrás de la edición, que el análisis prohibió (F4-A7).
- Sin `pullDomainEvents()`: los hechos del cupón son internos (analysis §5) — un cupón no
  publica nada al bus.

### 2.2 El descuento en `Order` — snapshot y prorrateo

`domain.promotion` calcula **cuánto** se descuenta del total; `domain.order` decide **cómo
se reparte** entre sus líneas — el cupón no conoce líneas (frontera), y el reparto es
aritmética del pedido, no de la promoción.

- VO nuevo `AppliedDiscount(String code, String type, BigDecimal value, Money amount)` en
  `domain.order`: snapshot puro (I-23), tipos planos deliberadamente — NO referencia
  `DiscountType` ni nada de promotion (ArchUnit lo impediría). Lo construye el caso de uso
  de checkout desde el resultado del port.
- `Order.checkout(...)` gana una sobrecarga con `AppliedDiscount` opcional. Con descuento:
  1. **Prorrateo** (I-23, analysis §2d): `discount_i = floor(amount × lineTotal_i / gross, 2)`
     (redondeo HACIA ABAJO) para todas las líneas menos la de mayor importe, que absorbe
     el resto (`amount − Σ demás`). DOWN y no HALF_UP: con N líneas iguales redondeando
     hacia arriba el resto podría quedar negativo; con DOWN el resto es ≥ 0 siempre.
     Garantía estructural: `Σ line_discount = amount` **siempre** — no es una propiedad
     que testear con suerte, es cómo está construido (el resto va por diferencia).
     Tests igualmente (§7).
  2. `OrderLine` gana `lineDiscount` (Money, CERO si no hay cupón) y `netTotal() = lineTotal − lineDiscount`.
  3. `TaxBreakdown.fromLines` agrupa por tipo sobre **`netTotal()`** — el cálculo hacia
     atrás (base = neto / (1 + %)) no cambia de mecánica, solo de entrada. Sin cupón,
     neto = bruto y el resultado es idéntico al actual (cero regresión).
  4. `total = Σ netTotal()`; I-21 garantiza total > 0 por construcción del cupón.
- La validación del mínimo de compra (`minOrderAmount`) se hace sobre el **total bruto**
  (antes de descontar), que es lo que el cliente entiende por "compra mínima 30 €".

## 3. Resolución de las 5 decisiones abiertas del analista

### Decisión D-F4-1 — Evolución de `OrderPaid`: schema v2, consumer bilingüe

| Opción | Trade-off |
|---|---|
| Relajar v1 (añadir `discount` opcional al schema existente) | Sin tocar notification-ms si ignorara campos extra — pero NO los ignora: valida con `additionalProperties: false`. Y muta el significado de "schemaVersion 1" retroactivamente: el mismo número describiría dos shapes. Precedente venenoso para el monorepo. |
| **`order-paid.v2.schema.json` + consumer acepta v1 y v2** ✅ | El número de versión vuelve a significar algo. El consumer de notification-ms ya enruta por `schemaVersion` (tolerancia de versión → DLQ si desconocida): pasar de "1 → procesa, resto → DLQ" a "1 y 2 → procesa" es el camino que ese diseño dejó preparado. Coste: un schema nuevo + un cambio pequeño en notification-ms. |

**Resuelto:** v2 = v1 + bloque opcional `discount { code, type (PERCENT|FIXED_AMOUNT),
value, amount (money) }` en el payload (los 4 requeridos DENTRO del bloque; el bloque en sí,
opcional). order-ms publica **siempre v2** desde este incremento (con o sin cupón — un
pedido sin cupón es v2 sin bloque). notification-ms: valida v1 con el schema v1 y v2 con el
v2 (los 4 eventos históricos del topic son v1 y el consumer arranca con `earliest`);
`OrderPaidEmailComposer` añade la línea "Cupón X: −N €" si el bloque viene. v1 **no se
toca ni se retira**: es historia publicada.

### Decisión D-F4-2 — Concurrencia de canjes: lock pesimista + COUNT derivado + constraint

| Opción | Trade-off |
|---|---|
| Contador `redeemed_count` en `promo_coupon` + optimistic locking | El cupón de campaña es UNA fila con miles de checkouts encima: la tasa de colisión optimista sería peor que la del stock (que al menos reparte entre productos). Y un contador que suma y resta (liberaciones) es la "columna que se desvía" que I-7 ya prohibió para stock. |
| **`SELECT … FOR UPDATE` sobre `promo_coupon` + COUNT de canjes activos bajo el lock** ✅ | Mismo criterio que la decisión 5 de fase 2: cuando la contención es LA norma, pesimista. El COUNT (índice sobre `(coupon_id, status)`) es consistente porque todo canje pasa por el lock del cupón. Derivado, nunca almacenado: `usos activos = COUNT(status IN (PENDING, CONFIRMED))`, espejo de `disponible = on_hand − Σ ACTIVE`. |

**Resuelto:** en el checkout, `CouponRepository.findByCodeLocking(code)` (FOR UPDATE) →
`coupon.quote(...)` con el COUNT y el "ya usado" leídos bajo el lock → insert del canje
PENDING. **Orden de locks en la transacción del checkout: primero cupón, después stock**
(documentado en `CheckoutUseCaseImpl`, como el orden ascendente de productIds de la
decisión 5): orden global fijo = cero interbloqueos nuevos. Última línea de defensa aunque
el código se rompa: **índice único parcial**
`UNIQUE (coupon_id, user_id) WHERE status <> 'RELEASED'` — I-20 (un canje activo por
cliente) lo garantiza Postgres, no la disciplina. Confirmación/liberación (`ResolveCouponRedemptionUseCase`)
no tocan el cupón: actualizan el canje por `orderId` (idempotente: ya resuelto = no-op,
como `releaseReservation()` — la carrera timer/callback tampoco debe romper aquí).

**Coste confesado:** el FOR UPDATE del cupón serializa los checkouts *que usan ese cupón*
(los checkouts sin cupón ni lo miran). En la campaña extrema del futuro, el paso siguiente
sería particionar en códigos de un solo uso (ya aplazado en el análisis) — no un contador.

### Decisión D-F4-3 — La consulta sin efectos: `ValidateCouponUseCase` (port in de promotion)

**Resuelto:** un solo port de lectura,
`ValidateCouponUseCase.validate(code, userId, grossTotal)` → `CouponQuote` xor
`CouponRejection`, **sin lock y sin efectos** (lectura simple, no FOR UPDATE: una foto
informativa puede quedar obsoleta un segundo después — da igual, el canje revalida). Lo usan:

1. `POST /cart/coupon` (aplicar): si válido → `Cart.applyCoupon(code)` y guarda; si no →
   error de negocio con el motivo (el sealed `CouponRejection` mapea 1:1 a mensajes).
2. La proyección de `GET /cart`: recalcula el estimado en cada lectura (validación
   perezosa); inválido → bloque `coupon { code, status: NOT_APPLICABLE, reason }` en la
   respuesta, la anotación NO se borra (analysis §2b).

El canje real (`RedeemCouponUseCase.redeem(code, userId, orderId, grossTotal)`) repite la
validación **bajo lock** vía el mismo `coupon.quote(...)` — la regla vive una vez, en el
dominio; los dos ports solo difieren en aislamiento y efectos.

### Decisión D-F4-4 — Prorrateo: resuelto en §2.2

Reparto proporcional con resto-por-diferencia a la línea de mayor importe (empate: la
primera en orden de líneas — determinista). La suma cuadra por construcción. Vive en
`Order`/`OrderLine`, no en promotion.

### Decisión D-F4-5 — API de administración: en la API de order-ms, rol gestor

**Resuelto** (el olor "pedidos gestiona cupones" ya está asumido y documentado — decisión
PO en el análisis): recursos nuevos en el OpenAPI de `-api` (el YAML lo evoluciona
api-designer, esto es el contrato conceptual):

| Recurso | Método | Rol | Notas |
|---|---|---|---|
| `/coupons` | POST | gestor | crear (UC-13); 409 si el código existe |
| `/coupons` | GET | gestor | listar con usos consumidos/restantes (UC-15) |
| `/coupons/{code}/deactivate` | POST | gestor | kill switch (UC-14), idempotente |
| `/cart/coupon` | PUT | cliente | aplicar/reemplazar anotación (UC-16); body `{code}`; error de negocio con motivo si no válido |
| `/cart/coupon` | DELETE | cliente | quitar (UC-17), idempotente |

Respuestas existentes que crecen (campos **opcionales**, no rompen a la web actual):
`GET /cart` (bloque `coupon` con estimado o motivo), `POST /orders` y `GET /orders/{id}`
(bloque `discount` snapshot + `grossTotal`). Deactivate como acción-recurso (`POST …/deactivate`)
y no `PATCH`: es la única mutación legal y con nombre de negocio — un PATCH genérico
invitaría a la edición que F4-A7 prohíbe.

## 4. Ports y casos de uso (naming estricto, viven en `application`)

```
application/
├─ promotion/                          ← paquete vigilado (I-25)
│  ├─ ValidateCouponUseCase        (in)  carrito: consulta sin efectos (D-F4-3)
│  ├─ RedeemCouponUseCase          (in)  checkout: valida bajo lock + canje PENDING
│  ├─ ResolveCouponRedemptionUseCase (in) confirm(orderId) / release(orderId), idempotentes
│  ├─ CreateCouponUseCase          (in)  gestor
│  ├─ DeactivateCouponUseCase      (in)  gestor
│  └─ ListCouponsUseCase           (in)  gestor
├─ port/out/promotion/
│  ├─ CouponRepository                   findByCode · findByCodeLocking · save · findAll
│  └─ CouponRedemptionRepository         insert · findByOrderId · countActiveByCoupon ·
│                                        existsActiveByCouponAndUser
```

Integración con los flujos existentes (los casos de uso de order/checkout se retocan, no
se rediseñan):

- `CheckoutUseCaseImpl`: si el carrito trae cupón → `redeemCoupon.redeem(...)` (antes de
  los locks de stock, D-F4-2) → construye `AppliedDiscount` → `Order.checkout(..., discount)`.
  Rechazo → excepción de negocio con el `CouponRejection`, el checkout entero aborta (I-19
  lo da el rollback de LA transacción — gratis, ninguna coordinación nueva).
- `HandlePaymentOutcomeUseCaseImpl` (PAID) → `resolveRedemption.confirm(orderId)`;
  (PAYMENT_FAILED definitivo) → `release(orderId)`. `ExpireOrderUseCaseImpl` → `release(orderId)`.
  Sin cupón, ambos son no-op (findByOrderId vacío). Misma tx física que la transición
  (decisión 2 de fase 2, mismo razonamiento: comparten proceso y BD).
- El vaciado del carrito post-checkout ya borra la clave entera de Redis → la anotación
  del cupón muere con él, cero código nuevo.

## 5. Persistencia — changelog Liquibase nuevo

Tablas del esquema lógico del análisis (§6) tal cual: `promo_coupon` (única por `code`),
`promo_redemption` (índice `(coupon_id, status)` para el COUNT + único parcial de D-F4-2),
columnas nullables `discount_*` en `orders` y `line_discount_amount` en `order_line`
(NULL = pedidos pre-cupones: sin backfill, sin migración de datos). `order_id` en
`promo_redemption` **sin FK real** a `orders` (misma regla que `pay_payment_intent`, ya
justificada). Adapter en `arqui-order-ms-infrastructure-promotion`: Spring Data JDBC,
`applyPersistedVersion` **no** hace falta (ni Coupon ni Redemption se guardan dos veces en
una tx; si algún día pasa, la regla de la casa ya existe).

## 6. Frontend y notification-ms (cierre del incremento)

- **Web**: input de cupón en el carrito (aplicar/quitar, mensajes por motivo), total con
  descuento en carrito → checkout → confirmación → detalle de pedido ("Subtotal / Cupón
  VERANO10 −10 € / Total").
- **CMS**: página Cupones (listar con usos, crear, desactivar) — rol gestor, patrón de la
  gestión de stock.
- **notification-ms**: schema v2 junto al v1 en su contract test; composer añade la línea
  de cupón. Nada más se toca.

## 7. Plan de tests (lo que qa exigirá)

| Capa | Qué |
|---|---|
| Dominio promotion | `Coupon.create` (I-21: límites de Percent, mínimo > valor en Fixed, ventana), `quote` (los 7 rechazos del sealed, cada uno con su caso), `CouponRedemption` (máquina de 3 estados, resolución idempotente) |
| Dominio order | Prorrateo: reparto exacto, resto a la línea mayor, Σ line_discount = amount con importes incómodos (0,01 €, tres líneas iguales, un céntimo de resto); `TaxBreakdown` desde netos = resultado neto correcto Y sin cupón idéntico al actual (regresión) |
| Use case | Checkout con cupón feliz; cada rechazo aborta TODO (ni pedido ni reserva ni canje); confirm/release en PAID/EXPIRED/PAYMENT_FAILED; no-op sin cupón |
| Contrato | `OrderPaid` v2 valida con y sin bloque discount; v1 sigue validando eventos históricos; contract test consumer (notification-ms) contra ambos schemas |
| ArchUnit | I-25 (las dos reglas de §1) |
| Concurrencia | Test de integración: N checkouts concurrentes contra cupón con `max_redemptions = 1` → exactamente 1 canje (el patrón del test de concurrencia de stock de fase 2) |

## 8. Orden de implementación propuesto

1. Dominio promotion + prorrateo en Order/TaxBreakdown (arch21 + tests) — sin tocar nada más compila y pasa regresión.
2. Contrato: OpenAPI (api-designer) + `order-paid.v2.schema.json`.
3. Liquibase + adapter `-promotion` + wiring de casos de uso (dev-backend-boot4).
4. Integración checkout/desenlaces + publisher a v2 + REST (dev-backend-boot4).
5. notification-ms: v2 + línea en el composer (dev-backend-boot4).
6. Web + CMS (react-expert).
7. E2E en vivo: crear cupón en CMS → aplicar → pagar → email con descuento (criterio de hecho).

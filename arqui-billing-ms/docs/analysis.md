# Análisis de negocio y dominio — Facturación / `billing-ms` (fase 4, segundo incremento)

> **Entrada para el diseño técnico** ([design.md](design.md)). Análisis de dominio sin
> decisiones de implementación. Redactado por ARCH-21 (2026-07-12) para que **otro agente
> implemente el micro sin necesitar la conversación original**: este doc + design.md son la
> fuente completa.
>
> Decisión de arquitectura tomada con el PO (2026-07-12, ver §2): **Facturación es un
> MICROSERVICIO nuevo (`billing-ms`)**, tercer consumer de `arqui.order.events` — no un
> módulo de order-ms. Este análisis la justifica y la concreta.
>
> **Criterio de hecho del incremento**: "una compra en vivo con factura" — el cliente
> compra, y desde el detalle del pedido descarga su factura en PDF con numeración
> correlativa; el gestor ve el listado de facturas en el CMS. Dos compras seguidas producen
> números consecutivos.

---

## 1. Qué ES facturación en esta v1 (y qué no)

Una **factura** es el documento fiscal inmutable que acredita una venta ya cobrada. Nace
como reacción a un hecho consumado (`OrderPaid`) y a partir de ahí solo se consulta.

**Decisión de alcance central (F4B-A1)**: v1 emite **factura simplificada** (equivalente al
"ticket" del RD 1619/2012): no requiere identificar fiscalmente al cliente (sin NIF ni
dirección fiscal del comprador). Esto no es un recorte arbitrario — es lo que permite que la
factura se construya **al 100 % desde el evento `OrderPaid` v2**, sin resolver PII contra
ningún otro micro y sin tocar user-ms ni el checkout.

| Dentro (v1) | Fuera (explícitamente aplazado, con disparador en §7) |
|---|---|
| Factura simplificada emitida automáticamente al pagar | Factura completa con NIF/datos fiscales del cliente |
| Serie anual única + número correlativo sin huecos | Series múltiples (por canal, por tienda) |
| Desglose de IVA por tipo (copiado del evento) | Cálculo de IVA propio (lo calcula order-ms; billing NO recalcula) |
| Descuento de cupón reflejado (bloque `discount` de v2) | — |
| Descarga en PDF por el cliente (web) y el gestor (CMS) | Envío de la factura por email (adjunto en notification-ms) |
| Datos del emisor (la tienda) por configuración, congelados en cada factura | Multi-emisor / marketplace |
| — | **Rectificativas** (requiere evento de cancelación/refund que hoy no existe) |
| — | Veri*factu / SII / TicketBAI, firma electrónica |
| — | Facturación retroactiva de pedidos anteriores al despliegue (F4B-A2) |

## 2. Por qué microservicio y no módulo de order-ms

El precedente del repo son dos decisiones opuestas y ambas correctas: `payment` y
`promotion` se quedaron DENTRO de order-ms. La analogía falla para facturación en lo
esencial — la tabla es el argumento completo:

| Criterio | payment / promotion (módulos) | facturación |
|---|---|---|
| ¿Camino crítico del checkout? | Sí (el pedido no llega a PAID sin ellos) | **No** — ocurre después de PAID, 100 % diferible |
| ¿Comparte transacción con el pedido? | Sí (canje/cobro atómicos con el pedido, misma `orderdb`) | **No** — reacciona a un hecho consumado |
| ¿Frontera de integración existente? | No había; extraer obligaba a inventarla | **Ya existe: `OrderPaid` v2**, diseñado para consumers downstream |
| Invariantes propias | Idempotencia de cobros / canje-reserva | Numeración correlativa sin huecos, inmutabilidad, retención legal |
| Ritmo de cambio | Con el checkout | Con la normativa fiscal (ajeno al pedido) |
| Política de datos | Operacional (archivable) | Inmutable, retención ~6 años — no debe hipotecar el archivado de `orderdb` |

Además order-ms ya carga con carrito + pedidos + stock + réplica + `payment` + `promotion`:
un módulo más lo consolida como "everything-service". El coste marginal del micro es bajo
porque **todo tiene plantilla en el repo**: el consumer calca el patrón de notification-ms
(fase 3), el resource server calca cualquier micro Boot 4, y no necesita outbox (§5).

**Coste asumido y explícito**: séptimo servicio en local (memoria/arranque), una BD lógica
más, una ruta más en el gateway, y consistencia eventual visible (la factura tarda segundos
en existir tras el pago — la web debe contemplarlo).

## 3. Event Storming

### 3a. Emisión (automática, sin actor humano)

```
[order-ms]                    [billing-ms · Invoice]
    │                               │
    ├─ OrderPaid v1/v2 (Kafka) ────►│ ¿ya facturado este pedido? → sí: ack y fin (idempotente)
    │                               │ asigna número: serie del año + correlativo (I-1)
    │                               │ congela snapshot: líneas, IVA, descuento, total,
    │                               │   datos del emisor vigentes (I-3, I-4)
    │                               │ FacturaEmitida (hecho interno, NO viaja al bus — §5)
    ├─ OrderExpired ───────────────►│ ignorar con ack (no se factura lo no cobrado)
```

### 3b. Consulta y descarga

```
[Cliente (web)]                     [billing-ms]
    ├─ VerFactura(orderId) ────────►│ solo si la factura es suya (userId del JWT) → datos
    ├─ DescargarPdf(invoiceId) ────►│ renderiza el PDF desde los datos (I-6) → fichero

[Gestor (CMS)]
    ├─ ListarFacturas ─────────────►│ rol gestor → listado paginado
    ├─ DescargarPdf ───────────────►│ cualquier factura
```

No hay comandos de mutación. **Ninguna operación humana crea, edita o borra facturas.**

## 4. Agregados e invariantes

**`Invoice`** — único agregado. Nace completo con `issue(...)` y jamás muta: número
(serie + correlativo), fechas (emisión y pago), snapshot de líneas, desglose de IVA por
tipo, descuento opcional, total, snapshot del emisor, `orderId` y `userId` de referencia.

La **numeración** no es un agregado de negocio: es una invariante de infraestructura
(contador por serie) que el diseño resuelve técnicamente (design.md §4).

| # | Invariante |
|---|---|
| I-1 | Numeración **correlativa sin huecos** por serie; el número se asigna en la misma transacción que persiste la factura (si la emisión falla, el número no se consume) |
| I-2 | **Una factura por pedido** — `orderId` único; reentregas del evento no duplican |
| I-3 | La factura es **inmutable** tras emitirse; toda corrección futura es un documento nuevo (rectificativa, fuera de v1) |
| I-4 | Los importes son **copia literal del evento** — billing jamás recalcula contra precios o impuestos vivos |
| I-5 | **Sin PII del bus ni del micro**: la simplificada no lleva datos del cliente; `userId` se guarda solo para autorizar la descarga |
| I-6 | El PDF es **proyección determinista** de los datos persistidos: regenerable, nunca fuente de verdad |
| I-7 | Consumo **idempotente** por `eventId` (patrón `processed_events` del monorepo) |
| I-8 | La **serie** se deriva del año de emisión (`F2026`), no del año de pago — el edge 31-dic/1-ene se resuelve a favor de la fecha de emisión |

## 5. Qué necesita y de dónde sale

| Dato | Fuente | Nota |
|---|---|---|
| Líneas, cantidades, precios unitarios | `OrderPaid.payload.lines` | snapshot ya en el evento |
| Desglose IVA por tipo (base, cuota) | `payload.taxBreakdown` | order-ms lo calculó al pagar; I-4 |
| Descuento (código, tipo, importe) | `payload.discount` (solo v2, opcional) | con v1 histórico no habría bloque — v1 se acepta pero no se factura retroactivo (F4B-A2), así que en la práctica siempre v2 |
| Total y moneda | `payload.total` | neto de descuento, IVA incluido |
| Fecha de pago | `payload.paidAt` | figura en la factura junto a la de emisión |
| Datos del emisor (razón social, NIF, dirección) | configuración del micro (F4B-A5) | se **congelan** en cada factura: si la config cambia, las emitidas no |
| Cliente | **nada** | simplificada: no aplica (F4B-A1) |

**Eventos que produce: ninguno en v1.** Nadie consume un hipotético `InvoiceIssued` hoy;
montar outbox+relay sin consumidor es ceremonia (YAGNI). Disparador para añadirlo: el
primer consumidor real (p. ej. notification-ms adjuntando la factura al email).

## 6. Asunciones para el PO (F4B-A1 … F4B-A7)

| # | Asunción | Si el PO dice que no… |
|---|---|---|
| F4B-A1 | v1 = factura **simplificada**, sin datos fiscales del cliente | hay que añadir NIF/dirección fiscal a user-ms + snapshot en checkout: crece el alcance a 3 micros |
| F4B-A2 | **Sin retroactividad**: se facturan solo pedidos pagados tras el despliegue (consumer arranca en `latest`) | rebobinar el topic y facturar histórico con fecha de emisión actual |
| F4B-A3 | **Sin rectificativas** en v1 (no existe evento de refund/cancelación) | bloqueado: exige primero `OrderRefunded` en order-ms |
| F4B-A4 | PDF **bajo demanda**, no se archiva binario (I-6 lo permite) | almacenar el PDF en emisión (objeto binario en BD o disco) |
| F4B-A5 | Datos del emisor por **configuración** del micro | UI de gestión del emisor en CMS (más alcance) |
| F4B-A6 | **Una serie anual** única `F<año>` | modelar series múltiples desde el día 1 |
| F4B-A7 | La factura **no viaja por email** en v1 — solo descarga web/CMS | notification-ms necesita el PDF: aparece el evento/endpoint interno que v1 evita |

## 7. Aplazados y sus disparadores de activación

- **Factura completa (con NIF)** → cuando el PO quiera clientes B2B o lo pida un cliente
  real: datos fiscales en perfil (user-ms) + snapshot fiscal en checkout (order-ms) +
  UC "solicitar factura completa".
- **Rectificativas** → cuando exista `OrderRefunded`/`OrderCancelled` en `arqui.order.events`.
- **Adjuntar al email** → primer consumidor de `InvoiceIssued`; entonces outbox en billing.
- **Veri*factu / SII** → solo con obligación legal real; cambiaría emisión (encadenado de
  hashes, envío a AEAT) — otra razón por la que billing separado paga: nada de eso tocaría
  el checkout.

## 8. Criterio de hecho (verificable E2E)

1. Compra en vivo (web → gateway → order-ms → pago mock) → el pedido queda PAID.
2. En segundos, el detalle del pedido en la web muestra "Factura" y descarga un PDF con:
   número `F2026-N`, fechas, líneas, desglose de IVA, descuento si hubo cupón, total y
   datos del emisor.
3. Una segunda compra produce `F2026-(N+1)` — correlativo verificado.
4. El gestor ve ambas facturas en el CMS y puede descargarlas.
5. Reentrega manual del evento (o replay) NO duplica factura.

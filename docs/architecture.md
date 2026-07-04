# Arquitectura cross-service — Monorepo `arqui`

Topología **real y verificada** a fecha 2026-07. Lo diseñado-pero-no-cableado se marca
explícitamente como tal: un agente no debe asumir infraestructura que no existe.

## Topología

```
        ┌─────────────────────────────┐      ┌──────────────────────┐
        │          arqui-web          │      │    arqui-web-vue     │
        │  web :5174    ·  cms :5175  │      │  (Vue, LEGADO :5173, │
        │        (React 19)           │      │    en retirada)      │
        └──────────────┬──────────────┘      └──────────┬───────────┘
                       │ REST + JWT                     │ REST + JWT
                       └───────────────┬────────────────┘
                                       ▼
                                ┌─────────────┐
                                │  user-ms    │ emite y valida JWT
                                │  REST :8081 │
                                └─────────────┘
 ┌─────────────┐              ┌──────────────────┐
 │ catalog-ms  │              │ notification-ms  │
 │ REST :8083  │              │ REST + SSE :8082 │──► SMTP mailpit :1025 (local)
 │ gRPC :9090  │──► Redis     │                  │
 └─────────────┘   (caché)    └──────────────────┘
```

BDs (database-per-service lógico, 3 BDs en un Postgres local):
`user-ms → userdb` · `catalog-ms → catalogdb` · `notification-ms → notificationdb`.

## Comunicación síncrona (REST / gRPC)

| Llamante | Llamado | Protocolo | Para qué |
|---|---|---|---|
| arqui-web (web y cms) | user-ms :8081 | REST + JWT | login, gestión de usuarios (`VITE_API_BASE_URL`) |
| — | catalog-ms :8083 / :9090 | REST / gRPC | **expuesto sin consumidor interno hoy**; clientes externos o futuros |
| — | notification-ms :8082 | REST / SSE | **expuesto sin llamante cableado hoy** |

gRPC solo lo expone catalog-ms (:9090). Ningún módulo del monorepo lo consume todavía.

## Comunicación asíncrona (eventos) — BROKER ACTIVO, SIN PRODUCTORES/CONSUMIDORES

- **Kafka está levantado** en [docker/docker-compose.yml](../docker/docker-compose.yml)
  (KRaft, un broker): `localhost:9092` desde el host, `kafka:29092` entre contenedores.
  UI de inspección: kafka-ui en `http://localhost:8090`.
- **Ningún micro tiene todavía producer/consumer**: los eventos de dominio existen solo
  **in-process** (p. ej. `NotificationSentEvent` en el dominio de notification-ms).
- Los primeros topics reales llegarán con la tienda (order-ms/product-ms, ver sección de
  arquitectura objetivo); hasta entonces el broker está vacío.

## Persistencia

- **Database-per-service, sagrado**: `userdb`, `catalogdb`, `notificationdb`. En local son 3 BDs
  lógicas en un único Postgres ([docker/postgres/init](../docker/postgres/init)); en despliegue
  real serían instancias separadas. Ningún micro toca la BD de otro.
- Migraciones de BD → convención común en [conventions.md](conventions.md).
- catalog-ms usa Redis como caché (contenedor `redis` en compose).

## Autenticación (estado real)

- user-ms **emite** JWT firmados con **RS256** (clave privada solo en user-ms) y publica la
  clave pública en `GET /.well-known/jwks.json`. Roles en claim `roles`; detalle en
  [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md).
- catalog-ms y notification-ms son **resource servers**: validan los tokens contra ese JWKS
  (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`, fetch lazy + caché — arrancan
  aunque user-ms esté caído). Todos sus endpoints exigen token salvo actuator y swagger.
- Ningún micro salvo user-ms puede emitir tokens: es la razón de RS256 frente a un
  secreto HMAC compartido.

## Ampliación tienda — arquitectura objetivo (DISEÑADA, NO IMPLEMENTADA)

> **Nada de esta sección existe en código a fecha 2026-07.** Es el diseño objetivo de la tienda.
> Las premisas que lo justifican (escala de campaña, equipos por dominio) están en
> [design-drivers.md](design-drivers.md) — toda decisión de esta sección se evalúa contra ellas.

```
        ┌────────────────────────────┐          ┌──────────────┐
        │  arqui-web                 │          │ pago (mock)  │
        │  web :5174   ·  cms :5175  │          └──────▲───────┘
        └─────┬────────┬─────────┬───┘                 │ port PaymentGateway
        REST + JWT     │         │                     │
   ┌──────────▼──┐ ┌───▼─────────┴──┐        ┌─────────┴─────────────┐
   │  user-ms    │ │  product-ms    │        │  order-ms  :8084      │
   │  :8081      │ │  :8085 (NUEVO) │        │  (NUEVO)              │
   │  JWT, dirs  │ │  fichas,precios│        │  carrito · pedidos    │
   └─────────────┘ └───┬────────────┘        │  stock + reservas     │
                       │ ProductCreated,     │  réplica de producto  │
                       │ PriceChanged…       └───┬───────────▲───────┘
                       ▼                         │ OrderPaid │ Product*
   ═══════════════════ Kafka (NUEVO) ═══════════════════════════════
        ▲ CategoryChanged,                       │ OrderPaid
        │ TaxRateChanged                         ▼
   ┌────┴──────────────┐               ┌─────────────────────┐
   │  catalog-ms :8083 │               │ notification-ms     │
   │  MASTERDATA       │               │ :8082 · emails      │
   └───────────────────┘               └─────────────────────┘
```

### Reparto de responsabilidades

| Servicio | Rol en la tienda | Estado |
|---|---|---|
| product-ms :8085 | **Nuevo.** Fuente de verdad de ficha de producto y precio. Publica `ProductCreated/Updated`, `PriceChanged`, `ProductDiscontinued`. BD `productdb`. | por crear |
| order-ms :8084 | **Nuevo.** Carrito (Redis, TTL), pedidos, **stock y reservas** (transacción local en `orderdb`), réplica local de producto/precio, pago vía port `PaymentGateway` (adapter mock). Publica `OrderPaid`, `OrderExpired`. | por crear |
| catalog-ms | **Se redefine como masterdata**: taxonomía de categorías, tipos de IVA, marcas. Publica eventos de referencia; **nunca en camino crítico** (se consume por eventos/caché). | existente |
| user-ms | Suma direcciones de envío (el pedido copia la dirección como snapshot inmutable). | existente |
| notification-ms | Consume `OrderPaid` → email de confirmación y entrega de productos digitales. | existente |

Stack de los micros nuevos: **Java 25 · Boot 4** (línea adelantada, ver
[conventions.md](conventions.md#heterogeneidad-de-stack-deliberada)). Hexagonal multi-módulo:
order-ms tiene dominio rico de verdad (máquina de estados de pedido).

### Principios de comunicación de la tienda

1. **Cero llamadas síncronas entre micros en el checkout.** La reserva de stock es una
   transacción local de order-ms; el precio se valida contra su réplica local. El gRPC de
   catalog-ms deja de estar en ningún flujo de compra.
2. **Publicación con Outbox** (tabla outbox en la BD del productor + relay a Kafka).
3. **Consumidores idempotentes** (tabla de eventos procesados) y DLQ por consumidor.
4. El precio de una línea de pedido es **snapshot**: se copia al confirmar, jamás referencia
   el precio vivo.

### Ciclo de vida del pedido

```
CREATED → PENDING_PAYMENT → PAID → SHIPPED → DELIVERED
              │        │              (digital: DELIVERED directo)
              ▼        ▼
          EXPIRED   PAYMENT_FAILED     PAID → CANCELLED (con refund)
```

La reserva de stock nace con el pedido (`PENDING_PAYMENT`, TTL ~15 min) y se confirma o libera
según el resultado del pago — todo local a order-ms; solo la notificación viaja por eventos.

### Fases de implementación

| Fase | Entrega | Criterio de hecho |
|---|---|---|
| 0 ✅ | Kafka en compose + resource server JWT en **todos** los micros | **Completada 2026-07**: evento de prueba fluyó; 401 sin token / 200 con token verificados en catalog y notification |
| 1 | product-ms + gestión de productos en CMS | alta de producto desde CMS visible en web |
| 2 | order-ms: carrito, checkout, pago mock, outbox | una compra completa (aunque fea) funciona |
| 3 | notification consume `OrderPaid`; frontend de checkout pulido; entrega digital | email real (mailpit) tras comprar |
| 4 | cupones, facturación, transportista, reviews, wishlist | incremental, cada uno con su diseño previo |

Regla de las fases: **cada fase termina con algo comprable/demostrable**. Si la fase 2 no
permite completar una compra, la fase 2 no está terminada.

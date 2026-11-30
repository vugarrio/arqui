# Arquitectura cross-service — Monorepo `arqui`

Topología **real y verificada** a fecha 2026-08 (fases 0-6 cerradas y mergeadas). Lo
diseñado-pero-no-cableado se marca explícitamente como tal: un agente no debe asumir
infraestructura que no existe.

## Topología

```mermaid
flowchart TB
    subgraph FRONT["Frontends"]
        WEB["arqui-web · React 19<br/>web :5174 · cms :5175"]
        VUE["arqui-web-vue<br/>LEGADO :5173, en retirada"]
    end

    GW["gateway :8080 · /api/** (SCG reactivo)<br/>CORS · JWT edge · X-Trace-Id · traza W3C"]

    subgraph MICROS["Microservicios"]
        USER["user-ms · REST :8081<br/>emite JWT RS256 · publica JWKS"]
        CAT["catalog-ms · REST :8083 · gRPC :9090<br/>masterdata"]
        NOTIF["notification-ms · REST + SSE :8082<br/>email · SMS · push web"]
        PROD["product-ms · REST :8085<br/>fichas y precios"]
        ORDER["order-ms · REST :8084<br/>carrito · pedidos · stock<br/>payment · cupones"]
        BILL["billing-ms · REST :8086<br/>facturas · PDF"]
    end

    PLAT["arqui-platform (fase 6)<br/>BOM + arqui-security-starter<br/>librería, no proceso"]

    subgraph INFRA["Infraestructura"]
        KAFKA{{"Kafka :9092"}}
        REDIS{{"Redis :6379"}}
        SMTP{{"SMTP mailpit :1025"}}
        LGTM{{"otel-lgtm · OTLP :4318<br/>Grafana :3000"}}
    end

    WEB --> GW
    VUE -->|REST + JWT directo| USER
    GW --> USER & CAT & NOTIF & PROD & ORDER & BILL
    WEB -.->|SSE vía gateway| NOTIF

    PLAT -.->|dependencia| NOTIF & PROD & ORDER & BILL

    CAT -->|caché| REDIS
    ORDER -->|carrito| REDIS
    NOTIF -->|Pub/Sub fanout SSE| REDIS
    PROD -->|outbox| KAFKA
    ORDER -->|outbox + consumer| KAFKA
    KAFKA -->|"OrderPaid · OrderShipped<br/>OrderDelivered"| NOTIF
    KAFKA -->|OrderPaid| BILL
    NOTIF --> SMTP
    GW & USER & NOTIF & PROD & ORDER & BILL -.->|OTLP| LGTM
```

El gateway rutea `/api/auth|users|roles → user-ms`, `/api/catalog → catalog-ms (/api/v1)`,
`/api/notifications → notification-ms`, `/api/products → product-ms`,
`/api/cart|orders|stock|coupons|payments|admin → order-ms` y `/api/invoices → billing-ms`
(sin rewrite salvo catalog y notification; `/api/products/published/**` y
`/api/payments/bank-callback` son públicas también en el edge). **El cutover está hecho
(fase 1)**: los tres `.env` de arqui-web apuntan a `http://localhost:8080/api` y ninguna
pantalla de React llama a un micro en directo. El único cliente que sigue atacando a un micro
es el legado arqui-web-vue. El CORS por-micro sigue configurado como red de seguridad, pero
en el flujo real solo actúa el del gateway.

BDs (database-per-service lógico, 6 BDs en un Postgres local):
`user-ms → userdb` · `catalog-ms → catalogdb` · `notification-ms → notificationdb` ·
`product-ms → productdb` · `order-ms → orderdb` · `billing-ms → billingdb`.

## Comunicación síncrona (REST / gRPC)

| Llamante | Llamado | Protocolo | Para qué |
|---|---|---|---|
| arqui-web (web y cms) | user-ms :8081 (vía gateway) | REST + JWT | login, gestión de usuarios y roles (`VITE_API_BASE_URL=http://localhost:8080/api`) |
| arqui-web-vue (legado) | user-ms :8081 (directo) | REST + JWT | login del front en retirada; no pasa por el gateway |
| arqui-web (web) | order-ms :8084 (vía gateway) | REST + JWT | carrito, checkout, pago, consulta de pedidos |
| arqui-web (cms) | order-ms :8084 (vía gateway) | REST + JWT (ROLE_ADMIN) | backoffice: listado/detalle de pedidos, ship/deliver (`/api/admin/orders/**`) y consulta/entrada de stock (`/api/stock/**`) — fase 4 |
| arqui-web (web) | billing-ms :8086 (vía gateway) | REST + JWT | factura del pedido y descarga del PDF (dueño) — fase 4 |
| arqui-web (cms) | billing-ms :8086 (vía gateway) | REST + JWT (ROLE_ADMIN) | listado paginado de facturas (`GET /api/invoices`) — fase 4 |
| arqui-web (cms) | product-ms :8085 (vía gateway) | REST + JWT (ROLE_ADMIN) | alta y gestión de fichas de producto y precios — fase 1 |
| arqui-web (web) | notification-ms :8082 (vía gateway) | SSE + JWT | stream de notificaciones en tiempo real (toasts) — fase 5 |
| — | catalog-ms :8083 / :9090 | REST / gRPC | **expuesto sin consumidor interno hoy**; clientes externos o futuros |
| banco mock (ACL de order-ms) | order-ms :8084 (`/api/payments/bank-callback`) | REST, sin JWT (HMAC) | callback asíncrono del cobro |

gRPC solo lo expone catalog-ms (:9090). Ningún módulo del monorepo lo consume todavía.
**Cero llamadas síncronas entre micros en el checkout**: order-ms valida precio y stock
contra su réplica/datos locales, nunca contra product-ms en caliente (design-drivers.md).

## Comunicación asíncrona (eventos) — 2 productores, 3 consumidores

> El **porqué** de Outbox vs `KafkaTemplate` directo y de serialización manual vs
> deserializer automático está en [messaging-patterns.md](messaging-patterns.md); aquí solo
> el qué implementa cada micro.

- **Kafka está levantado** en [docker/docker-compose.yml](../docker/docker-compose.yml)
  (KRaft, un broker): `localhost:9092` desde el host, `kafka:29092` entre contenedores.
  UI de inspección: kafka-ui en `http://localhost:8090`.
- **product-ms** publica con patrón **Outbox** (tabla `outbox` en `productdb` + relay
  `@Scheduled`), topic **`arqui.product.events`** con key = `productId` (orden garantizado
  por agregado), envelope versionado (`eventId` UUIDv7, `schemaVersion`, `occurredOn`,
  `payload`). Eventos: `ProductPublished`, `ProductUpdated`, `PriceChanged`,
  `ProductDiscontinued`. JSON Schema en
  [arqui-product-ms/contracts/](../arqui-product-ms/contracts/), con test de contrato del
  productor. Detalle: [arqui-product-ms/docs/design.md](../arqui-product-ms/docs/design.md#42-outbox).
- **order-ms es el primer consumer real del monorepo**: `@KafkaListener` sobre
  `arqui.product.events` (grupo `order-ms`) mantiene una réplica local de producto/precio
  (`product_replica`) — idempotente vía tabla `processed_events` (dedupe por `eventId`),
  con **DLQ propia** `arqui.order.dlq.product-events` para eventos venenosos o con
  `schemaVersion` desconocida (no tumba el consumer). Este patrón (idempotencia + DLQ) es el
  que copiarán los siguientes consumers del monorepo.
- **order-ms también publica**: mismo patrón Outbox, topic **`arqui.order.events`** con
  key = `orderId`, eventos `OrderPaid` (**siempre `schemaVersion` 2 desde fase 4**, con o sin
  cupón), `OrderExpired` v1 y — desde fase 5 — los hitos de backoffice `OrderShipped` v1 y
  `OrderDelivered` v1. JSON Schema en
  [arqui-order-ms/contracts/](../arqui-order-ms/contracts/). Detalle:
  [arqui-order-ms/docs/design.md](../arqui-order-ms/docs/design.md#44-outbox).
- **notification-ms consume `OrderPaid`, `OrderShipped` y `OrderDelivered`** (fases 3 y 5):
  email de confirmación de compra + entrega digital (`digitalAssetRef` enlazados) y **push web
  en tiempo real** de los tres hitos. Mismo patrón de consumer que order-ms (idempotencia
  `processed_events` + DLQ `arqui.notification.dlq.order-events`); ignora con ack los eventos
  que no reconoce (p. ej. `OrderExpired`). Como el evento no lleva email (sin PII en el bus),
  resuelve el destinatario con `GET /users/{id}` a user-ms **fuera del camino crítico**,
  autenticado con una cuenta de servicio interina (seed 104, hasta el OAuth2 futuro). Diseño:
  [arqui-notification-ms/docs/design-fase3-order-paid.md](../arqui-notification-ms/docs/design-fase3-order-paid.md)
  y [sse-multipod-fanout.md](../arqui-notification-ms/docs/sse-multipod-fanout.md).
- **billing-ms consume `OrderPaid` v1/v2** (fase 4, tercer consumer): emite la factura
  simplificada inmutable con numeración correlativa sin huecos (misma transacción:
  contador `FOR UPDATE` + factura + `processed_events`); DLQ
  `arqui.billing.dlq.order-events`; ignora `OrderExpired` con ack; arranca en `latest`
  (sin retroactividad). **No publica eventos** (nadie consume `InvoiceIssued`; sin outbox
  a propósito). Diseño: [arqui-billing-ms/docs/design.md](../arqui-billing-ms/docs/design.md).
- **El push web NO viaja por Kafka** (fase 5): el reparto de una notificación web entre pods de
  notification-ms usa **Redis Pub/Sub** (fanout efímero, conmutable con
  `notification.web.fanout=redis|local`), la durabilidad/replay la da Postgres (catch-up de no
  leídas al abrir el stream, siempre por el registro local del pod) y la entrega al navegador es
  **SSE** (`GET /api/notifications/stream` vía gateway, con heartbeat). Tres problemas, tres
  tecnologías — el razonamiento completo en
  [sse-multipod-fanout.md](../arqui-notification-ms/docs/sse-multipod-fanout.md). La ingesta por
  Kafka del canal web (§4 de ese doc) sigue siendo futura.
- catalog-ms sigue sin producer/consumer hasta que se implemente su masterdata (categorías,
  IVA, marcas) — hoy product-ms y order-ms mantienen sus réplicas de masterdata sembradas
  por Liquibase (contexto `local`), no por evento.

## Persistencia

- **Database-per-service, sagrado**: `userdb`, `catalogdb`, `notificationdb`, `productdb`,
  `orderdb`, `billingdb`. En local son 6 BDs lógicas en un único Postgres
  ([docker/postgres/init](../docker/postgres/init)); en despliegue real serían instancias
  separadas. Ningún micro toca la BD de otro.
- Migraciones de BD → convención común en [conventions.md](conventions.md).
- Redis tiene **tres usos distintos**, deliberadamente separados: caché de catalog-ms; **store
  del carrito** de order-ms (agregado de sesión, TTL deslizante ~7 días — nunca en la misma
  transacción que Postgres, ver
  [arqui-order-ms/docs/design.md](../arqui-order-ms/docs/design.md#6-redis-para-el-carrito)); y
  **Pub/Sub de fanout SSE** en notification-ms (fase 5) — canal efímero, sin durabilidad: si no
  hay nadie escuchando, el mensaje se pierde y el replay lo cubre Postgres.
- **Persistencia deliberadamente heterogénea**: los dos micros legacy usan JPA; los cuatro
  nuevos usan **Spring Data JDBC** — decisión 2026-07-06, ver
  [conventions.md](conventions.md#otras-convenciones-transversales).

### Qué usa cada micro

| Micro | BD | Mecanismo principal | SQL a mano |
|---|---|---|---|
| **user-ms** | `userdb` | **JPA / Hibernate** — `JpaRepository` + `Specification` | — |
| **catalog-ms** | `catalogdb` (+ Redis caché) | **JPA / Hibernate** | — |
| **product-ms** | `productdb` | **Spring Data JDBC** — `CrudRepository` | **`JdbcClient`** |
| **order-ms** | `orderdb` (+ Redis carrito) | **Spring Data JDBC** — `CrudRepository`, `@MappedCollection` | **`JdbcClient`**; `NamedParameterJdbcTemplate` solo en los 2 adapters con `batchUpdate` (`stock_movement`, upsert de `stock_reservation`) |
| **billing-ms** | `billingdb` | **Spring Data JDBC** — `CrudRepository` | **`JdbcClient`** |
| **notification-ms** | `notificationdb` | **Spring Data JDBC** — `CrudRepository` + `@Query` | **`JdbcClient`** |
| **gateway** | — | sin persistencia | — |

**Cuándo se baja a SQL a mano** (y solo en estos tres casos — fuera de ellos, Spring Data):

1. **`SELECT … FOR UPDATE`**: un `@Query` propio no puebla la colección `@MappedCollection`,
   así que devolvería el agregado mutilado. El adapter toma el lock sobre las filas raíz con
   SQL y **acto seguido** carga el agregado completo con `findAllById`.
2. **Tablas que no son agregados**: read models (`product_replica`), libros append-only
   (`stock_movement`), `outbox`, `processed_events`. No tienen identidad de dominio ni
   versión; un `CrudRepository` ahí es ceremonia.
3. **Búsqueda paginada con filtros dinámicos**: el número de condiciones varía por request —
   ni derived query ni `@Query` estático lo cubren.

**Qué API para SQL a mano**: `JdbcClient` es el preferente (decisión 2026-08-11, cierra D-9,
criterio en [conventions.md](conventions.md#otras-convenciones-transversales)).
`NamedParameterJdbcTemplate` se conserva únicamente donde el adapter escribe por lotes
(`batchUpdate`) — `JdbcClient.StatementSpec` no expone esa operación.

### Optimistic locking por micro

| Micro | Estrategia | Agregados con `@Version` | Lock pesimista | Conflicto → |
|---|---|---|---|---|
| **order-ms** | `@Version` + `FOR UPDATE` donde la contención **es la norma** | `Order`, `StockItem`, `PaymentIntent`, `Coupon`, `CouponRedemption` | `stock_item` (decisión 5 / I-7), `promo_coupon` (D-F4-2) | `409 CONFLICT` en REST; el scheduler de expiración lo **ignora** (es el perdedor esperado de la carrera con el pago) |
| **product-ms** | `@Version` | `Product` | — | `409 CONFLICT` |
| **billing-ms** | **Ninguna, a propósito**: el agregado es insert-only (I-3), un `@Version` haría que `save()` intentara UPDATE | — | `invoice_series` `FOR UPDATE` (numeración sin huecos, I-1) | — |
| **notification-ms** | Ninguna. `Persistable`/`isNew` solo distingue INSERT de UPDATE con id asignado — **no es control de concurrencia** | — | — | — |
| **user-ms** | `@Version` (cierra D-2, 2026-08-11) | `User` | — | `409 CONFLICT` |
| **catalog-ms** | **Ninguna** ⚠️ | — | — | last-write-wins silencioso; fuera de alcance por ahora (micro externo, §0) |

Dos reglas que valen para cualquier adapter nuevo:

- **El `@Version` viaja CON el agregado** (se carga en `reconstitute`, se sincroniza tras
  `save`) — nunca se relee de BD antes de guardar, o deja de detectar conflictos de verdad
  (bug real cazado y corregido en order-ms, 2026-07-08).
- **El `FOR UPDATE` exige transacción activa.** Sin ella el lock se suelta al acabar la
  sentencia y es decorativo. La frontera transaccional la pone `BeanConfiguration` en
  `bootstrap`, no el adapter.

**Límite conocido del `@Version` interno de user-ms**: protege la ventana entre el `findById`
y el `save` dentro de una misma petición (dos escrituras casi simultáneas, reintentos, doble
click). **No** cubre el escenario "dos pantallas abiertas y guardadas con minutos de
diferencia" — ahí el segundo `save` relee una versión ya incrementada y detecta el conflicto
igual, pero el cliente nunca supo que su copia estaba obsoleta hasta el 409. Cerrarlo del todo
exige exponer `version` en el contrato REST (body o `If-Match`) y que el frontend la reenvíe;
queda fuera de alcance a propósito, no es un olvido.

## Autenticación (estado real)

- user-ms **emite** JWT firmados con **RS256** (clave privada solo en user-ms) y publica la
  clave pública en `GET /.well-known/jwks.json`. Roles en claim `roles`; detalle en
  [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md).
- catalog-ms, notification-ms, product-ms, order-ms y billing-ms son **resource servers**:
  validan los tokens contra ese JWKS (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`,
  fetch lazy + caché — arrancan aunque user-ms esté caído). Todos sus endpoints exigen token
  salvo actuator, swagger y las rutas públicas explícitas: `GET /api/products/published/**`
  (catálogo web sin login) y `POST /api/payments/bank-callback` (sistema externo, autenticado
  aparte por **HMAC-SHA256** sobre el body, no por JWT — el banco mock no tiene token).
  **Desde la fase 6** cuatro de ellos — notification-ms, order-ms, product-ms y billing-ms —
  lo hacen vía `arqui-security-starter` (converter de roles único + `CurrentUser`): la identidad
  sale SIEMPRE del `sub` del JWT validado y `x-user-id` queda como traza, no como entrada
  ([conventions.md](conventions.md#plataforma-compartida-arqui-platform--bom--security-starter-fase-6)).
  **catalog-ms es la deuda abierta de la fase 6**: conserva su `SecurityConfig` propia hasta que
  se suba de Boot 4.0.6.
- Ningún micro salvo user-ms puede emitir tokens: es la razón de RS256 frente a un
  secreto HMAC compartido.

## Trazabilidad (estado real)

- **Trazas W3C activas en los 7 servicios** (Micrometer Tracing + bridge OTel). El gateway
  continúa el `traceparent` entrante o inicia traza nueva, y la propaga a los micros — la
  inyección de la cabecera la hace el propio tracer (Spring Cloud Gateway), no código manual.
  El mismo traceId aparece en los logs de todos los saltos y vuelve al cliente en `X-Trace-Id`
  ([TraceIdResponseFilter](../arqui-gateway/src/main/java/com/empresa/gateway/filter/TraceIdResponseFilter.java),
  que lee el span del tracer).
- **Gotcha Boot 4 — ya solo aplica a catalog-ms**: el módulo
  `spring-boot-micrometer-tracing-opentelemetry` trae la autoconfiguración pero **no** el bridge
  `io.micrometer:micrometer-tracing-bridge-otel` — sin las dos dependencias el tracer no se
  activa (falla en silencio). Los servicios ya migrados a `spring-boot-starter-opentelemetry`
  (gateway, product, order, notification) no lo sufren: el starter incluye el bridge. En Boot 3
  (user-ms) basta el bridge. En el gateway (WebFlux) hace falta además
  `spring.reactor.context-propagation: auto` para que traceId/spanId lleguen al MDC.
- **Logs unificados**: los 7 servicios comparten `logback-spring.xml` y patrón
  `[app,traceId,spanId,x-external-request-id,userId:...]`; el userId lo extrae el gateway
  del JWT validado y viaja como cabecera `x-user-id` que Micrometer Baggage vuelca al MDC
  de cada micro (sin filtros) — convención completa en
  [conventions.md](conventions.md#logging-unificado-en-los-7-servicios).
- **Backend LGTM en el compose**: hay collector escuchando — el contenedor
  `grafana/otel-lgtm` (Grafana+Loki+Tempo+Prometheus, OTLP :4318). **6 de los 7 servicios
  exportan las 3 señales** (gateway, user-ms, product-ms, order-ms, notification-ms y
  billing-ms desde 2026-08-01); **solo falta catalog-ms** (Boot 4.0/SDK 1.55: se instrumentará
  al subirlo a 4.1). Los Boot 4 usan el starter oficial `spring-boot-starter-opentelemetry`
  (incluye el bridge) y user-ms, sin starter en Boot 3.5, las piezas sueltas (exporter OTLP +
  registry OTLP + appender). **La asimetría prevista para user-ms no existe: también manda
  logs a Loki** — Boot 3.5 ya trae `OtlpLoggingAutoConfiguration`.
- **Trazabilidad E2E, verificada (2026-07-16)**: una compra por el gateway produce el
  waterfall **`gateway → order-ms`** en Tempo, localizable con el `X-Trace-Id` de la
  respuesta, y desde el span se salta a los logs de Loki de ambos servicios. **La traza cruza
  servicios en llamadas síncronas** (también notification-ms → user-ms, con el span del
  consumer Kafka como raíz) y **no cruza el outbox**: el checkout y el relay son dos trazas
  distintas, tal como predice el patrón. Waterfalls y detalle en
  [observability.md](observability.md); cómo instrumentar un micro (plantilla por versión de
  Boot), toggles por perfil, URLs de Grafana y gotchas, ahí mismo.

## Ampliación tienda — estado real por fases (0-6 implementadas)

> **Estado a 2026-08-07**: gateway, product-ms, order-ms (con cupones y backoffice),
> notification-ms (email + push web SSE), billing-ms y la plataforma `arqui-platform` están
> **implementados, verificados E2E y mergeados a main** (fases 0-6, ver tabla al final). Lo
> único que sigue sin cablear del diseño original es la **masterdata de catalog-ms**
> (`CategoryChanged`/`TaxRateChanged`), marcado explícitamente abajo, más las piezas de fase 4
> que nunca se abordaron (transportista, reviews, wishlist). Las premisas que justifican el
> diseño completo (escala de campaña, equipos por dominio) están en
> [design-drivers.md](design-drivers.md) — toda decisión de esta sección se evalúa contra ellas.

```mermaid
flowchart TB
    FRONT["web :5174 · cms :5175<br/>REST + JWT + SSE"]
    GW["gateway :8080 ✅<br/>routing · CORS · JWT edge · traza W3C"]

    USER["user-ms :8081 ✅<br/>JWT + JWKS"]
    PROD["product-ms :8085 ✅<br/>fichas · precios"]
    ORDER["order-ms :8084 ✅<br/>carrito · pedidos · stock<br/>cupones · backoffice<br/>módulo interno payment"]
    CAT["catalog-ms :8083<br/>MASTERDATA ⏳ no implementada"]
    NOTIF["notification-ms :8082 ✅<br/>email · entrega digital · push web SSE"]
    BILL["billing-ms :8086 ✅<br/>facturas · PDF"]
    BANK["banco mock<br/>callback asíncrono HMAC ✅"]

    FRONT --> GW
    GW --> USER & PROD & ORDER & CAT & NOTIF & BILL
    ORDER -->|ACL| BANK

    KAFKA{{"Kafka :9092 · arqui.product.events · arqui.order.events"}}
    PROD -->|"Product* · PriceChanged ✅"| KAFKA
    ORDER -->|"OrderPaid v2 · OrderExpired<br/>OrderShipped · OrderDelivered ✅"| KAFKA
    CAT -.->|"CategoryChanged · TaxRateChanged ⏳"| KAFKA
    KAFKA -->|"Product* ✅"| ORDER
    KAFKA -->|"Paid · Shipped · Delivered ✅"| NOTIF
    KAFKA -->|"OrderPaid ✅"| BILL
```

### Reparto de responsabilidades

| Servicio | Rol en la tienda | Estado |
|---|---|---|
| gateway :8080 | **✅ Operativo.** Punto único de entrada: **Spring Cloud Gateway clásico (reactivo/WebFlux)** — decisión por familiaridad: es el que opera en la empresa del autor. Única pieza del repo con WebFlux (no contamina: la convención imperativa aplica dentro de cada micro, no entre procesos). Routing, CORS centralizado, JWT en el edge, traza W3C + `X-Trace-Id`, `x-user-id` como traza. **Cero lógica de negocio.** | hecho; **cutover de arqui-web completado** (fase 1) |
| product-ms :8085 | **Nuevo.** Fuente de verdad de ficha de producto y precio. Publica `ProductPublished/Updated`, `PriceChanged`, `ProductDiscontinued` — el evento de creación se emite al **publicar**, no al crear el borrador (ver `arqui-product-ms/docs/design.md`). BD `productdb`. | **implementado** (fase 1) |
| order-ms :8084 | **Nuevo.** Carrito (Redis, TTL), pedidos, **stock y reservas** (transacción local en `orderdb`), réplica local de producto/precio (primer consumer del monorepo), **módulo interno `payment`** con banco mock + callback HMAC — ver abajo —, **subdominio de promociones/cupones** y **backoffice admin** (`/api/admin/orders/**` ship/deliver + entrada de stock). Publica `OrderPaid` v2, `OrderExpired`, `OrderShipped`, `OrderDelivered`. | **implementado** (fases 2 y 4): compra completa por API y por navegador |
| catalog-ms | **Se redefine como masterdata**: taxonomía de categorías, tipos de IVA, marcas. Publica eventos de referencia; **nunca en camino crítico** (se consume por eventos/caché). | existente; **masterdata ⏳ no implementada**, y deuda de fase 6 (sin security-starter) y de observabilidad |
| user-ms | Suma direcciones de envío (el pedido copia la dirección como snapshot inmutable). | existente |
| notification-ms | Consume `OrderPaid`/`OrderShipped`/`OrderDelivered` → email de confirmación, entrega de productos digitales y **push web SSE en tiempo real** (registro local de emitters + heartbeat, catch-up de no leídas, fanout Redis Pub/Sub multi-pod). | **implementado** (fases 3 y 5) |
| billing-ms :8086 | **Nuevo (fase 4).** Factura simplificada inmutable desde `OrderPaid` (numeración sin huecos por serie anual, `billingdb`), consulta dueño/gestor y **PDF bajo demanda** (OpenPDF). No publica eventos. Gateway: `/api/invoices/**`. | **implementado**; flujo pago→factura→PDF verificado E2E por API (2026-08-01) |
| arqui-platform | **Nuevo (fase 6).** No es un servicio: agregador Maven con el **BOM** (`arqui-platform-bom`) y el **`arqui-security-starter`** (converter de roles único, chain por defecto retirable, `CurrentUser` con la identidad del `sub`). Adoptado por notification-ms, order-ms, product-ms y billing-ms. | **implementado**; el `arqui-observability-starter` se implementó y se **descartó** por decisión del PO — la observabilidad vuelve al patrón por-micro |

**Pagos: módulo, no micro (decisión 2026-07).** El dominio de pagos (máquina de estados
`PaymentIntent → AUTHORIZED/FAILED/...`, idempotencia de cobros, registro auditable, adapter
del banco mock con **callback asíncrono**) vive como paquete `payment` **dentro de order-ms**,
tratado como si fuera un micro: tablas propias que nadie más toca, se le habla por su
interfaz, frontera vigilada con ArchUnit. **Disparadores de extracción** a payment-ms (si
aparece uno, se extrae; hasta entonces, no): alcance PCI-DSS real, equipo dedicado a pagos,
múltiples PSPs con conciliación, u otro consumidor de pagos además de pedidos.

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
5. **Defensa en profundidad**: el gateway valida JWT en el edge (rechazo barato), pero cada
   micro re-valida contra el JWKS. Nunca se asume "ya lo validó el de delante".

### Ciclo de vida del pedido

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: checkout (CREATED es efímero,<br/>dentro de la transacción)
    PENDING_PAYMENT --> PAID: cobro OK
    PENDING_PAYMENT --> PAYMENT_FAILED: cobro KO
    PENDING_PAYMENT --> EXPIRED: TTL ~15 min
    PAID --> SHIPPED: backoffice (fase 4)
    PAID --> DELIVERED: 100 % digital, directo
    SHIPPED --> DELIVERED: backoffice (fase 4)
    PAID --> CANCELLED: refund — estado del dominio,<br/>SIN caso de uso implementado
    DELIVERED --> [*]
```

La reserva de stock nace con el pedido (`PENDING_PAYMENT`, TTL ~15 min) y se confirma o libera
según el resultado del pago — todo local a order-ms; solo la notificación viaja por eventos.
`SHIPPED` y `DELIVERED` los dispara el backoffice del CMS (fase 4) y cada transición publica su
evento, que notification-ms convierte en push web (fase 5). `CANCELLED` existe en el modelo
sellado pero **ninguna transición lo alcanza todavía**: no hay caso de uso de cancelación ni
refund.

### Fases de implementación

| Fase | Entrega | Criterio de hecho |
|---|---|---|
| 0 ✅ | Kafka en compose + resource server JWT en **todos** los micros | **Completada 2026-07**: evento de prueba fluyó; 401 sin token / 200 con token verificados en catalog y notification |
| 1 ✅ | product-ms + gestión de productos en CMS + cutover de frontends al gateway | **Completada 2026-07-07**: alta de producto desde CMS visible en web, pasando por el gateway — verificado E2E |
| 2 ✅ | order-ms: carrito, checkout, módulo `payment` con banco mock (callback asíncrono), outbox | **Completada 2026-07-08**: compra completa verificada por API y por navegador (login → stock → carrito → checkout → pago → PAID, `OrderPaid` publicado) |
| 3 ✅ | notification consume `OrderPaid`; entrega digital (email + web); frontend | **Completada 2026-07-11**: compra digital en vivo → DELIVERED directo → email real en mailpit con "Tus descargas" + tarjeta de descargas en la web |
| 4 ✅ (parcial) | incremental, cada entrega con su diseño previo: **cupones** (subdominio de promociones dentro de order-ms), **facturación** (billing-ms), **backoffice de pedidos + stock** en el CMS | **Entregado y mergeado**: cupones y backoffice `ship/deliver` + stock batch (2026-07-13); billing-ms con flujo pago→`OrderPaid`→factura `F2026-N`→PDF verificado E2E por API (2026-08-01). **No abordados: transportista, reviews, wishlist** |
| 5 ✅ | notificaciones **push web en tiempo real**: `OrderShipped`/`OrderDelivered` en order-ms, consumer + canal web en notification-ms, SSE con heartbeat y catch-up, fanout Redis Pub/Sub multi-pod, campanita y toasts en arqui-web | **Completada 2026-07-19** (merge `0d982ac`): E2E multi-pod verificado — un envío desde el CMS aparece como toast en la web sin recargar |
| 6 ✅ | plataforma compartida `arqui-platform`: BOM + `arqui-security-starter`; la identidad sale del `sub` del JWT y `x-user-id` deja de ser entrada | **Completada 2026-07-20** (merge `8c0e35d`): adoptado por notification-ms, order-ms, product-ms y billing-ms, ataques con `x-user-id` falsificada neutralizados en vivo. **Deuda: catalog-ms sin adoptar** (Boot 4.0.6). El `arqui-observability-starter` se descartó por decisión del PO |
| futura, **sin decidir** | OAuth2/OIDC: Keycloak como authorization server, Google como IdP federado, user-ms queda solo como perfil | plan completo en [security-oauth2.md](security-oauth2.md) — se decidirá tras la tienda |

Regla de las fases: **cada fase termina con algo comprable/demostrable**. Si la fase 2 no
permite completar una compra, la fase 2 no está terminada.

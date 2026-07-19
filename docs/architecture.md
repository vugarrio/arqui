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
                       │ REST + JWT (directo HOY;       │ REST + JWT
                       │ cutover al gateway pendiente)  │
                       └───────────────┬────────────────┘
              ┌────────────────────────┼──────────────────────────────────────────────────────┐
              │  gateway :8080  /api/**│(SCG reactivo)                                         │
              │  CORS · JWT edge · X-Trace-Id · traza W3C                                      │
              └───────┬────────────────┬───────────────┬───────────────┬───────────────┬────────┘
                      ▼                ▼               ▼               ▼               ▼
               ┌─────────────┐  ┌─────────────┐ ┌──────────────────┐ ┌──────────────────┐ ┌──────────────────┐
               │  user-ms    │  │ catalog-ms  │ │ notification-ms  │ │  product-ms       │ │  order-ms         │
               │  REST :8081 │  │ REST :8083  │ │ REST + SSE :8082 │ │  REST :8085       │ │  REST :8084       │──► SMTP mailpit
               │  JWT + JWKS │  │ gRPC :9090  │ │                  │ │  JWT + JWKS       │ │  JWT + JWKS       │    :1025 (local)
               └─────────────┘  └──┬──────────┘ └──────────────────┘ └────┬──────────────┘ └──┬───────────┬────┘
                                   └──► Redis (caché)                    └──► Kafka (outbox)   │           └──► Kafka (outbox + consumer)
                                                                                                └──► Redis (carrito)
```

El gateway rutea `/api/auth|users → user-ms`, `/api/catalog → catalog-ms (/api/v1)`,
`/api/notifications → notification-ms`, `/api/products → product-ms`, `/api/cart|orders|stock|payments|admin → order-ms`
(sin rewrite: cada micro expone la misma ruta que el gateway; `/api/products/published/**` y
`/api/payments/bank-callback` son públicas también en el edge). Los frontends todavía llaman a
user-ms en directo; el cutover a `:8080` llega con el cierre de la fase 1 (por eso el CORS
por-micro sigue vivo).

BDs (database-per-service lógico, 5 BDs en un Postgres local):
`user-ms → userdb` · `catalog-ms → catalogdb` · `notification-ms → notificationdb` ·
`product-ms → productdb` · `order-ms → orderdb`.

## Comunicación síncrona (REST / gRPC)

| Llamante | Llamado | Protocolo | Para qué |
|---|---|---|---|
| arqui-web (web y cms) | user-ms :8081 | REST + JWT | login, gestión de usuarios (`VITE_API_BASE_URL`) |
| arqui-web (web) | order-ms :8084 (vía gateway) | REST + JWT | carrito, checkout, pago, consulta de pedidos |
| arqui-web (cms) | order-ms :8084 (vía gateway) | REST + JWT (ROLE_ADMIN) | backoffice: listado/detalle de pedidos, ship/deliver (`/api/admin/orders/**`) y consulta/entrada de stock (`/api/stock/**`) — fase 4 |
| — | catalog-ms :8083 / :9090 | REST / gRPC | **expuesto sin consumidor interno hoy**; clientes externos o futuros |
| — | notification-ms :8082 | REST / SSE | **expuesto sin llamante cableado hoy** |
| — | product-ms :8085 | REST | **expuesto sin llamante cableado hoy**; el CMS lo consumirá en fase 3 |
| banco mock (ACL de order-ms) | order-ms :8084 (`/api/payments/bank-callback`) | REST, sin JWT (HMAC) | callback asíncrono del cobro |

gRPC solo lo expone catalog-ms (:9090). Ningún módulo del monorepo lo consume todavía.
**Cero llamadas síncronas entre micros en el checkout**: order-ms valida precio y stock
contra su réplica/datos locales, nunca contra product-ms en caliente (design-drivers.md).

## Comunicación asíncrona (eventos) — order-ms ya PRODUCE y CONSUME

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
  key = `orderId`, eventos `OrderPaid` y `OrderExpired`. JSON Schema en
  [arqui-order-ms/contracts/](../arqui-order-ms/contracts/). Detalle:
  [arqui-order-ms/docs/design.md](../arqui-order-ms/docs/design.md#44-outbox).
- **notification-ms consume `OrderPaid`** (fase 3): email de confirmación de compra +
  entrega digital (`digitalAssetRef` enlazados). Mismo patrón de consumer que order-ms
  (idempotencia `processed_events` + DLQ `arqui.notification.dlq.order-events`); ignora
  `OrderExpired` con ack. Como el evento no lleva email (sin PII en el bus), resuelve el
  destinatario con `GET /users/{id}` a user-ms **fuera del camino crítico**, autenticado
  con una cuenta de servicio interina (seed 104, hasta OAuth2/fase 5). Diseño:
  [arqui-notification-ms/docs/design-fase3-order-paid.md](../arqui-notification-ms/docs/design-fase3-order-paid.md).
- **billing-ms consume `OrderPaid` v1/v2** (fase 4, tercer consumer): emite la factura
  simplificada inmutable con numeración correlativa sin huecos (misma transacción:
  contador `FOR UPDATE` + factura + `processed_events`); DLQ
  `arqui.billing.dlq.order-events`; ignora `OrderExpired` con ack; arranca en `latest`
  (sin retroactividad). **No publica eventos** (nadie consume `InvoiceIssued`; sin outbox
  a propósito). Diseño: [arqui-billing-ms/docs/design.md](../arqui-billing-ms/docs/design.md).
- catalog-ms sigue sin producer/consumer hasta que se implemente su masterdata (categorías,
  IVA, marcas) — hoy product-ms y order-ms mantienen sus réplicas de masterdata sembradas
  por Liquibase (contexto `local`), no por evento.

## Persistencia

- **Database-per-service, sagrado**: `userdb`, `catalogdb`, `notificationdb`, `productdb`,
  `orderdb`. En local son 5 BDs lógicas en un único Postgres
  ([docker/postgres/init](../docker/postgres/init)); en despliegue real serían instancias
  separadas. Ningún micro toca la BD de otro.
- Migraciones de BD → convención común en [conventions.md](conventions.md).
- catalog-ms usa Redis como caché; **order-ms usa Redis como store del carrito** (agregado de
  sesión, TTL deslizante ~7 días — nunca en la misma transacción que Postgres, ver
  [arqui-order-ms/docs/design.md](../arqui-order-ms/docs/design.md#6-redis-para-el-carrito)).
- **Persistencia deliberadamente heterogénea**: user-ms usa JPA; product-ms y order-ms (y los
  micros nuevos que les sigan) usan **Spring Data JDBC** — decisión 2026-07-06, ver
  [conventions.md](conventions.md#otras-convenciones-transversales).
- **Optimistic locking correcto**: `@Version` viaja CON el agregado (se carga en
  `reconstitute`, se sincroniza tras `save`) — nunca se relee de BD antes de guardar, o el
  `@Version` no detecta conflictos de verdad (bug real cazado y corregido en order-ms,
  2026-07-08). Aplica a cualquier adapter JDBC nuevo del monorepo.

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
  **Desde la fase 6** los Boot 4 lo hacen vía `arqui-security-starter` (converter de roles
  único + `CurrentUser`): la identidad sale SIEMPRE del `sub` del JWT validado y `x-user-id`
  queda como traza ([conventions.md](conventions.md#plataforma-compartida-arqui-platform--bom--starters-fase-6)).
- Ningún micro salvo user-ms puede emitir tokens: es la razón de RS256 frente a un
  secreto HMAC compartido.

## Trazabilidad (estado real)

- **Trazas W3C activas en los 6 servicios** (Micrometer Tracing + bridge OTel). El gateway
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
- **Logs unificados**: los 6 servicios comparten `logback-spring.xml` y patrón
  `[app,traceId,spanId,x-external-request-id,userId:...]`; el userId lo extrae el gateway
  del JWT validado y viaja como cabecera `x-user-id` que Micrometer Baggage vuelca al MDC
  de cada micro (sin filtros) — convención completa en
  [conventions.md](conventions.md#logging-unificado-en-los-6-servicios).
- **Backend LGTM en el compose**: hay collector escuchando — el contenedor
  `grafana/otel-lgtm` (Grafana+Loki+Tempo+Prometheus, OTLP :4318). **6 de los 7 servicios
  exportan las 3 señales** (gateway, user-ms, product-ms, order-ms, notification-ms y —
  desde la fase 6 — billing-ms); **solo falta catalog-ms** (Boot 4.0/SDK 1.55, adoptará al
  subir a 4.1 — [observability.md](observability.md)). Los Boot 4 lo hacen vía
  `arqui-observability-starter` (deps alineadas + install del appender + defaults OFF) y
  user-ms, sin starter en Boot 3.5, las piezas sueltas (exporter OTLP + registry OTLP +
  appender). **La asimetría prevista para user-ms no existe: también manda logs a Loki** —
  Boot 3.5 ya trae `OtlpLoggingAutoConfiguration`.
- **Trazabilidad E2E, verificada (2026-07-16)**: una compra por el gateway produce el
  waterfall **`gateway → order-ms`** en Tempo, localizable con el `X-Trace-Id` de la
  respuesta, y desde el span se salta a los logs de Loki de ambos servicios. **La traza cruza
  servicios en llamadas síncronas** (también notification-ms → user-ms, con el span del
  consumer Kafka como raíz) y **no cruza el outbox**: el checkout y el relay son dos trazas
  distintas, tal como predice el patrón. Waterfalls y detalle en
  [observability.md](observability.md); cómo instrumentar un micro (plantilla por versión de
  Boot), toggles por perfil, URLs de Grafana y gotchas, ahí mismo.

## Ampliación tienda — arquitectura objetivo (fases 1-2 IMPLEMENTADAS, resto diseñado)

> **Estado a 2026-07-08**: gateway, product-ms y order-ms están **implementados y verificados**
> (fases 0-2, ver tabla de fases más abajo). Lo que sigue sin cablear es la masterdata de
> catalog-ms (`CategoryChanged`/`TaxRateChanged`) — marcado explícitamente abajo. El
> consumo de `OrderPaid` por notification-ms está implementado (fase 3). Las premisas que justifican el
> diseño completo (escala de campaña, equipos por dominio) están en
> [design-drivers.md](design-drivers.md) — toda decisión de esta sección se evalúa contra ellas.

```
                    web :5174  ·  cms :5175
                              │ REST + JWT
                              ▼
                    ┌───────────────────┐
                    │  gateway :8080    │  routing · CORS · correlation-id      ✅ implementado
                    └─────────┬─────────┘  (valida JWT; los micros re-validan)
       ┌──────────┬───────────┼─────────────┬───────────────┐
       ▼          ▼           ▼             ▼               ▼
   user-ms   product-ms    order-ms     catalog-ms   notification-ms
    :8081      :8085         :8084        :8083           :8082
   JWT+JWKS  fichas,precios   │ carrito  MASTERDATA    emails
   ✅          ✅ ✅          │ pedidos · stock · réplica producto   ⏳ masterdata
                              │                                      no implementada
                              │ módulo interno `payment` (no es un micro)   ✅
                              └────ACL────► banco (mock, callback asíncrono)  ✅

   ══════════════════════ Kafka :9092 ══════════════════════════════
     publican: product-ms (Product*, PriceChanged) ✅ · order-ms (OrderPaid,
     OrderExpired) ✅ · catalog-ms (CategoryChanged, TaxRateChanged) ⏳ no implementado
     consumen: order-ms (Product*) ✅ · notification-ms (OrderPaid) ✅
              · billing-ms :8086 (OrderPaid → factura, fase 4) ✅
```

### Reparto de responsabilidades

| Servicio | Rol en la tienda | Estado |
|---|---|---|
| gateway :8080 | **✅ Operativo (2026-07).** Punto único de entrada: **Spring Cloud Gateway clásico (reactivo/WebFlux)** — decisión por familiaridad: es el que opera en la empresa del autor. Única pieza del repo con WebFlux (no contamina: la convención imperativa aplica dentro de cada micro, no entre procesos). Routing, CORS centralizado, JWT en el edge, traza W3C + `X-Trace-Id`. **Cero lógica de negocio.** Pendiente: cutover de los frontends (fase 1). | hecho |
| product-ms :8085 | **Nuevo.** Fuente de verdad de ficha de producto y precio. Publica `ProductPublished/Updated`, `PriceChanged`, `ProductDiscontinued` — el evento de creación se emite al **publicar**, no al crear el borrador (ver `arqui-product-ms/docs/design.md`). BD `productdb`. | **implementado** |
| order-ms :8084 | **Nuevo.** Carrito (Redis, TTL), pedidos, **stock y reservas** (transacción local en `orderdb`), réplica local de producto/precio (primer consumer del monorepo), y **módulo interno `payment`** con banco mock + callback HMAC — ver abajo. Publica `OrderPaid`, `OrderExpired`. | **implementado**: una compra completa funciona por API y por navegador |
| catalog-ms | **Se redefine como masterdata**: taxonomía de categorías, tipos de IVA, marcas. Publica eventos de referencia; **nunca en camino crítico** (se consume por eventos/caché). | existente |
| user-ms | Suma direcciones de envío (el pedido copia la dirección como snapshot inmutable). | existente |
| notification-ms | Consume `OrderPaid` → email de confirmación y entrega de productos digitales (submódulo `-messaging` nuevo; el resto del micro, intacto). | **implementado** (fase 3) |
| billing-ms :8086 | **Nuevo (fase 4).** Factura simplificada inmutable desde `OrderPaid` (numeración sin huecos por serie anual, `billingdb`), consulta dueño/gestor y **PDF bajo demanda** (OpenPDF). No publica eventos. Gateway: `/api/invoices/**`. | **implementado**; pendiente E2E con frontends |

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
| 1 ✅ | product-ms + gestión de productos en CMS + cutover de frontends al gateway | **Completada 2026-07-07**: alta de producto desde CMS visible en web, pasando por el gateway — verificado E2E |
| 2 ✅ | order-ms: carrito, checkout, módulo `payment` con banco mock (callback asíncrono), outbox | **Completada 2026-07-08**: compra completa verificada por API y por navegador (login → stock → carrito → checkout → pago → PAID, `OrderPaid` publicado) |
| 3 ✅ | notification consume `OrderPaid`; entrega digital (email + web); frontend | **Completada 2026-07-11**: compra digital en vivo → DELIVERED directo → email real en mailpit con "Tus descargas" + tarjeta de descargas en la web |
| 4 | cupones, facturación, transportista, reviews, wishlist | incremental, cada uno con su diseño previo |
| 5 (futura, **sin decidir**) | OAuth2/OIDC: Keycloak como authorization server, Google como IdP federado, user-ms queda solo como perfil | plan completo en [security-oauth2.md](security-oauth2.md) — se decidirá tras la tienda |

Regla de las fases: **cada fase termina con algo comprable/demostrable**. Si la fase 2 no
permite completar una compra, la fase 2 no está terminada.

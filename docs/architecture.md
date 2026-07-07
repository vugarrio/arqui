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
              ┌────────────────────────┼──────────────────────────────────────┐
              │  gateway :8080  /api/**│(SCG reactivo)                       │
              │  CORS · JWT edge · X-Trace-Id · traza W3C                    │
              └───────┬────────────────┬───────────────┬───────────────┬──────┘
                      ▼                ▼               ▼               ▼
               ┌─────────────┐  ┌─────────────┐ ┌──────────────────┐ ┌──────────────────┐
               │  user-ms    │  │ catalog-ms  │ │ notification-ms  │ │  product-ms       │
               │  REST :8081 │  │ REST :8083  │ │ REST + SSE :8082 │ │  REST :8085       │──► SMTP mailpit
               │  JWT + JWKS │  │ gRPC :9090  │ │                  │ │  JWT + JWKS       │    :1025 (local)
               └─────────────┘  └──┬──────────┘ └──────────────────┘ └────┬──────────────┘
                                   └──► Redis (caché)                    └──► Kafka (outbox)
```

El gateway rutea `/api/auth|users → user-ms`, `/api/catalog → catalog-ms (/api/v1)`,
`/api/notifications → notification-ms`, `/api/products → product-ms` (sin rewrite: el micro
expone la misma ruta que el gateway; `/api/products/published/**` es pública también en el
edge). Los frontends todavía llaman a user-ms en directo; el cutover a `:8080` llega con el
cierre de la fase 1 (por eso el CORS por-micro sigue vivo).

BDs (database-per-service lógico, 4 BDs en un Postgres local):
`user-ms → userdb` · `catalog-ms → catalogdb` · `notification-ms → notificationdb` ·
`product-ms → productdb`.

## Comunicación síncrona (REST / gRPC)

| Llamante | Llamado | Protocolo | Para qué |
|---|---|---|---|
| arqui-web (web y cms) | user-ms :8081 | REST + JWT | login, gestión de usuarios (`VITE_API_BASE_URL`) |
| — | catalog-ms :8083 / :9090 | REST / gRPC | **expuesto sin consumidor interno hoy**; clientes externos o futuros |
| — | notification-ms :8082 | REST / SSE | **expuesto sin llamante cableado hoy** |
| — | product-ms :8085 | REST | **expuesto sin llamante cableado hoy**; el CMS lo consumirá para cerrar la fase 1 |

gRPC solo lo expone catalog-ms (:9090). Ningún módulo del monorepo lo consume todavía.

## Comunicación asíncrona (eventos) — PRIMER PRODUCTOR REAL: product-ms

- **Kafka está levantado** en [docker/docker-compose.yml](../docker/docker-compose.yml)
  (KRaft, un broker): `localhost:9092` desde el host, `kafka:29092` entre contenedores.
  UI de inspección: kafka-ui en `http://localhost:8090`.
- **product-ms es el primer productor real**: patrón **Outbox** (tabla `outbox` en
  `productdb` + relay `@Scheduled`), topic **`arqui.product.events`** con key = `productId`
  (orden garantizado por agregado), envelope versionado (`eventId` UUIDv7, `schemaVersion`,
  `occurredOn`, `payload`). Eventos: `ProductPublished`, `ProductUpdated`, `PriceChanged`,
  `ProductDiscontinued`. JSON Schema de cada evento/versión en
  [arqui-product-ms/contracts/](../arqui-product-ms/contracts/), con test de contrato del
  productor. Detalle de diseño en
  [arqui-product-ms/docs/design.md](../arqui-product-ms/docs/design.md#42-outbox).
- **Sin consumidores todavía**: el topic tiene productor pero nadie lo lee. order-ms
  (fase 2) será el primer consumidor (réplica local de producto/precio); catalog-ms
  seguirá sin producer/consumer hasta que se implemente su masterdata (categorías, IVA,
  marcas) — hoy product-ms mantiene sus réplicas de masterdata sembradas por Liquibase
  (contexto `local`), no por evento.
- Los eventos de dominio de notification-ms siguen existiendo solo **in-process**
  (p. ej. `NotificationSentEvent`); no publica a Kafka.

## Persistencia

- **Database-per-service, sagrado**: `userdb`, `catalogdb`, `notificationdb`, `productdb`.
  En local son 4 BDs lógicas en un único Postgres
  ([docker/postgres/init](../docker/postgres/init)); en despliegue real serían instancias
  separadas. Ningún micro toca la BD de otro.
- Migraciones de BD → convención común en [conventions.md](conventions.md).
- catalog-ms usa Redis como caché (contenedor `redis` en compose).
- **Persistencia deliberadamente heterogénea**: user-ms usa JPA; product-ms (y los micros
  nuevos que le sigan) usa **Spring Data JDBC** — decisión 2026-07-06, ver
  [conventions.md](conventions.md#otras-convenciones-transversales).

## Autenticación (estado real)

- user-ms **emite** JWT firmados con **RS256** (clave privada solo en user-ms) y publica la
  clave pública en `GET /.well-known/jwks.json`. Roles en claim `roles`; detalle en
  [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md).
- catalog-ms, notification-ms y product-ms son **resource servers**: validan los tokens
  contra ese JWKS (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`, fetch lazy +
  caché — arrancan aunque user-ms esté caído). Todos sus endpoints exigen token salvo
  actuator, swagger y las rutas públicas explícitas de product-ms
  (`GET /api/products/published/**`, catálogo web sin login).
- Ningún micro salvo user-ms puede emitir tokens: es la razón de RS256 frente a un
  secreto HMAC compartido.

## Trazabilidad (estado real)

- **Trazas W3C activas en los 5 servicios** (Micrometer Tracing + bridge OTel). El gateway
  continúa el `traceparent` entrante o inicia traza nueva, y la propaga a los micros — la
  inyección de la cabecera la hace el propio tracer (Spring Cloud Gateway), no código manual.
  El mismo traceId aparece en los logs de todos los saltos y vuelve al cliente en `X-Trace-Id`
  ([TraceIdResponseFilter](../arqui-gateway/src/main/java/com/empresa/gateway/filter/TraceIdResponseFilter.java),
  que lee el span del tracer).
- **Gotcha Boot 4** (gateway, catalog, notification, product): el módulo
  `spring-boot-micrometer-tracing-opentelemetry` trae la autoconfiguración pero **no** el bridge
  `io.micrometer:micrometer-tracing-bridge-otel` — sin las dos dependencias el tracer no se
  activa (falla en silencio). En Boot 3 (user-ms) basta el bridge. En el gateway (WebFlux) hace
  falta además `spring.reactor.context-propagation: auto` para que traceId/spanId lleguen al MDC.
- **Logs unificados**: los 5 servicios comparten `logback-spring.xml` y patrón
  `[app,traceId,spanId,x-external-request-id,userId:...]`; el userId lo extrae el gateway
  del JWT validado y viaja como cabecera `x-user-id` que Micrometer Baggage vuelca al MDC
  de cada micro (sin filtros) — convención completa en
  [conventions.md](conventions.md#logging-unificado-en-los-5-servicios).
- **Sin collector todavía**: las trazas viven en logs (correlación), no se exportan. Cuando haya
  Tempo/Jaeger, migrar los cuatro Boot 4 al starter oficial `spring-boot-starter-opentelemetry`
  (incluye bridge + exporters OTLP) — referencia:
  [OpenTelemetry with Spring Boot (blog oficial, Boot 4.0)](https://spring.io/blog/2025/11/18/opentelemetry-with-spring-boot).
  No se usa ya porque sus exporters intentarían enviar a `localhost:4318` en cada ciclo sin
  nadie escuchando.

## Ampliación tienda — arquitectura objetivo (DISEÑADA, NO IMPLEMENTADA)

> **Nada de esta sección existe en código a fecha 2026-07.** Es el diseño objetivo de la tienda.
> Las premisas que lo justifican (escala de campaña, equipos por dominio) están en
> [design-drivers.md](design-drivers.md) — toda decisión de esta sección se evalúa contra ellas.

```
                    web :5174  ·  cms :5175
                              │ REST + JWT
                              ▼
                    ┌───────────────────┐
                    │  gateway :8080    │  routing · CORS · correlation-id
                    │  (NUEVO, fase 1)  │  (valida JWT; los micros re-validan)
                    └─────────┬─────────┘
       ┌──────────┬───────────┼─────────────┬───────────────┐
       ▼          ▼           ▼             ▼               ▼
   user-ms   product-ms    order-ms     catalog-ms   notification-ms
    :8081      :8085         :8084        :8083           :8082
   JWT+JWKS  fichas,precios   │ carrito  MASTERDATA    emails
                              │ pedidos · stock · réplica producto
                              │
                              │ módulo interno `payment` (no es un micro)
                              └────ACL────► banco (mock, callback asíncrono)

   ══════════════════════ Kafka :9092 ══════════════════════════════
     publican: product-ms (Product*, PriceChanged) · order-ms (OrderPaid,
     OrderExpired) · catalog-ms (CategoryChanged, TaxRateChanged)
     consumen: order-ms (Product*) · notification-ms (OrderPaid)
```

### Reparto de responsabilidades

| Servicio | Rol en la tienda | Estado |
|---|---|---|
| gateway :8080 | **✅ Operativo (2026-07).** Punto único de entrada: **Spring Cloud Gateway clásico (reactivo/WebFlux)** — decisión por familiaridad: es el que opera en la empresa del autor. Única pieza del repo con WebFlux (no contamina: la convención imperativa aplica dentro de cada micro, no entre procesos). Routing, CORS centralizado, JWT en el edge, traza W3C + `X-Trace-Id`. **Cero lógica de negocio.** Pendiente: cutover de los frontends (fase 1). | hecho |
| product-ms :8085 | **Nuevo.** Fuente de verdad de ficha de producto y precio. Publica `ProductPublished/Updated`, `PriceChanged`, `ProductDiscontinued` — el evento de creación se emite al **publicar**, no al crear el borrador (ver `arqui-product-ms/docs/design.md`). BD `productdb`. | **implementado** (rama `claude/fase1-product-ms`; para cerrar fase 1 faltan CMS y cutover) |
| order-ms :8084 | **Nuevo.** Carrito (Redis, TTL), pedidos, **stock y reservas** (transacción local en `orderdb`), réplica local de producto/precio, y **módulo interno `payment`** — ver abajo. Publica `OrderPaid`, `OrderExpired`. | por crear |
| catalog-ms | **Se redefine como masterdata**: taxonomía de categorías, tipos de IVA, marcas. Publica eventos de referencia; **nunca en camino crítico** (se consume por eventos/caché). | existente |
| user-ms | Suma direcciones de envío (el pedido copia la dirección como snapshot inmutable). | existente |
| notification-ms | Consume `OrderPaid` → email de confirmación y entrega de productos digitales. | existente |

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
| 1 | product-ms + gestión de productos en CMS + cutover de frontends al gateway (**el gateway ya está operativo** desde 2026-07) | alta de producto desde CMS visible en web, pasando por el gateway |
| 2 | order-ms: carrito, checkout, módulo `payment` con banco mock (callback asíncrono), outbox | una compra completa (aunque fea) funciona |
| 3 | notification consume `OrderPaid`; frontend de checkout pulido; entrega digital | email real (mailpit) tras comprar |
| 4 | cupones, facturación, transportista, reviews, wishlist | incremental, cada uno con su diseño previo |
| 5 (futura, **sin decidir**) | OAuth2/OIDC: Keycloak como authorization server, Google como IdP federado, user-ms queda solo como perfil | plan completo en [security-oauth2.md](security-oauth2.md) — se decidirá tras la tienda |

Regla de las fases: **cada fase termina con algo comprable/demostrable**. Si la fase 2 no
permite completar una compra, la fase 2 no está terminada.

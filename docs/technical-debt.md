# Deuda técnica — Monorepo `arqui`

Registro único de lo que sabemos que está mal o incompleto, con **por qué importa** y **cómo
se cierra**. No es un backlog de mejoras ni una lista de deseos: aquí solo entra lo que ya
tiene un coste real o lo tendrá bajo carga.

- **Última revisión:** 2026-08-09 (verificada contra el código, no contra la documentación).
- **Regla:** una deuda que se cierra **se borra de aquí**, no se marca como hecha. El
  histórico lo da git. Los identificadores **no se reutilizan ni se renumeran**: un hueco en
  la serie (hoy falta D-8) significa que esa deuda se cerró.
- Lo que ya está decidido y documentado **no** es deuda: el criterio vive en
  [conventions.md](conventions.md) y [architecture.md](architecture.md).

## Índice por severidad

| # | Deuda | Micro(s) | Severidad |
|---|---|---|---|
| [D-1](#d-1--notification-ms-no-cumple-la-convención-de-capa-de-aplicación) | Anotaciones Spring en la capa de aplicación | notification-ms | **Alta** |
| [D-2](#d-2--user-ms-y-catalog-ms-sin-control-de-concurrencia) | Sin `@Version`: last-write-wins silencioso | user-ms, catalog-ms | **Alta** |
| [D-3](#d-3--el-invariante-de-stock-i-7-no-está-probado-bajo-concurrencia) | I-7 sin test de contención real | order-ms | **Alta** |
| [D-4](#d-4--el-for-update-depende-de-una-transacción-que-nada-garantiza) | `FOR UPDATE` sin garantía de transacción | order-ms, billing-ms | Media |
| [D-5](#d-5--el-save-del-agregado-stockitem-reescribe-todas-las-reservas) | `save()` de `StockItem` reescribe todas las reservas | order-ms | Media |
| [D-6](#d-6--catalog-ms-fuera-de-la-plataforma-común) | Sin BOM, sin security-starter, sin observabilidad | catalog-ms | Media |
| [D-7](#d-7--dos-micros-sin-enforcement-arquitectónico) | Sin `ArchitectureTest` (ArchUnit) | user-ms, notification-ms | Media |
| [D-11](#d-11--el-orden-de-la-outbox-depende-de-que-el-id-sea-uuidv7) | El orden de publicación depende del formato del id, no del esquema | product-ms, order-ms | Media |
| [D-12](#d-12--las-reglas-archunit-de-naming-no-enforcean-lo-que-dicen) | Las tres reglas de naming pasan en verde sin comprobar lo que dicen | product-ms, order-ms, billing-ms | Media |
| [D-9](#d-9--dos-apis-distintas-para-el-mismo-sql-a-mano) | `JdbcClient` vs `NamedParameterJdbcTemplate` | billing-ms | Baja |
| [D-10](#d-10--la-identidad-de-stockmovement-la-asigna-el-adapter) | Identidad de `StockMovement` asignada en infraestructura | order-ms | Baja |

---

## D-1 — notification-ms no cumple la convención de capa de aplicación

**Severidad: alta** · `arqui-notification-ms`

La capa de aplicación de notification-ms depende de Spring, contra la convención que siguen
product-ms, order-ms y billing-ms (use cases sin framework, beans y frontera transaccional
declarados en `boot`):

- **7 use cases anotados con `@Service`** — `SendNotificationUseCaseImpl`,
  `SendBulkNotificationUseCaseImpl`, `ProcessOrderPaidUseCaseImpl`,
  `ProcessOrderStatusUseCaseImpl`, `ListNotificationsUseCaseImpl`,
  `GetNotificationUseCaseImpl`, `MarkNotificationAsReadUseCaseImpl`.
- **Un puerto de salida tipado con una clase de `spring-webmvc`**:
  `SseEmitterRegistryPort` importa
  `org.springframework.web.servlet.mvc.method.annotation.SseEmitter`.

**Por qué importa.** El `@Service` es el problema menor — es una anotación, y se quita. El
que duele es el puerto: `SseEmitter` es el modelo de push de **Servlet**. Un puerto de salida
tipado con él ata la capa de aplicación a esa tecnología concreta, así que migrar a WebFlux,
WebSocket o cualquier otro transporte obliga a tocar el **puerto**, no solo el adapter — que
es exactamente lo que la arquitectura hexagonal existe para evitar. Y como el puerto lo
implementan los adapters, el acoplamiento se propaga hacia arriba, no hacia abajo.

**Cómo se cierra.**

1. Definir un `SseConnection` propio de la capa de aplicación (id de conexión, usuario,
   método `send(evento)`, `close()`), y que `SseEmitterRegistryPort` se tipe con él.
   El adapter REST traduce `SseConnection` ↔ `SseEmitter`. **Este es el trabajo real**;
   ojo con la fase 5 (fanout multi-pod por Redis Pub/Sub), que es quien lo consume —
   ver [sse-multipod-fanout.md](../arqui-notification-ms/docs/sse-multipod-fanout.md).
2. Quitar los 7 `@Service` y declarar los use cases como `@Bean` en el `BeanConfiguration`
   de `boot`, poniendo ahí la frontera transaccional con el helper `transactional(...)`
   (mismo patrón que [product-ms](../arqui-product-ms/arqui-product-ms-boot/src/main/java/com/arqui/product/boot/config/BeanConfiguration.java)).
   Cuidado al mover la frontera: hoy la transacción la abre el proxy de `@Service`, y al
   pasarla a `boot` hay que verificar que sigue cubriendo el save + `processed_events` en el
   mismo commit.
3. **Alinear el naming de puertos y adaptadores en la misma pasada.** notification-ms usa la
   convención `<Concepto>OutPort` + `<Concepto>OutAdapter`; la del monorepo es capacidad sin
   sufijo + `<Tecnología><NombrePuerto>`
   ([§5](hexagonal-microservices-conventions.md#5-convenciones-de-nombres)): `EmailSenderOutPort`
   → `EmailSender`, `EmailOutAdapter` → `SmtpEmailSender`, y así los 8 puertos y 9 adaptadores.
   **No es una tarea aparte**: el paso 1 ya obliga a retipar `SseEmitterRegistryPort` y el paso 2
   a reescribir los 7 use cases que los referencian, así que quien cierre esta deuda tiene esos
   ficheros abiertos delante. Hacerlo en dos pasadas duplica el diff sin ganar nada.
4. Añadir el `ArchitectureTest` (ver [D-7](#d-7--dos-micros-sin-enforcement-arquitectónico))
   para que no vuelva a ocurrir, con la formulación de [D-12](#d-12--las-reglas-archunit-de-naming-no-enforcean-lo-que-dicen).

> **Lo que NO es deuda aquí:** la **persistencia de notification-ms ya es Spring Data JDBC**
> y cumple la convención — `spring-boot-starter-data-jdbc`, `NotificationPersistenceRepository`
> extiende `CrudRepository`, entidad con `@Table`/`@Id`. No hay nada que migrar en esa capa.

---

## D-2 — user-ms y catalog-ms sin control de concurrencia

**Severidad: alta** · `arqui-user-ms`, `arqui-catalog-ms`

Ninguna entidad JPA de los dos micros legacy lleva `@Version`. `UserJpaEntity` y
`TipoViaEntity` no tienen columna de versión ni ningún otro mecanismo.

**Por qué importa.** Dos ediciones concurrentes del mismo registro: la segunda pisa la
primera **en silencio**, sin error ni traza. En user-ms el caso concreto son los roles — dos
administradores editando permisos a la vez y uno de los dos cambios desaparece. Un fallo de
permisos que no deja rastro en los logs es de los más caros de diagnosticar.

**Cómo se cierra.** Por micro: `@Version` en la entidad + columna en Liquibase + traducir
`OptimisticLockingFailureException` a `409 CONFLICT` en el `RestExceptionHandler` (user-ms
hoy no lo maneja; copiar el de
[product-ms](../arqui-product-ms/arqui-product-ms-infrastructure/arqui-product-ms-infrastructure-rest/src/main/java/com/arqui/product/infrastructure/rest/exception/RestExceptionHandler.java)).
El frontend tendrá que recargar y reintentar ante el 409 — no es un cambio solo de backend.

---

## D-3 — El invariante de stock (I-7) no está probado bajo concurrencia

**Severidad: alta** · `arqui-order-ms`

`disponible = on_hand − Σ reservas ACTIVE ≥ 0` es el invariante que motivó toda la decisión 5
(lock pesimista), y **no hay ningún test que lo ejercite con concurrencia real**. Existen
`ExpirationConcurrencyIT` y `CouponRedemptionIT`, pero ninguno lanza N checkouts en paralelo
sobre el mismo producto.

**Por qué importa.** Es el único invariante del micro que **no se puede probar con un test de
dominio puro**: depende del lock, del orden de adquisición y de la frontera transaccional —
tres cosas que viven fuera del dominio. Hoy la garantía descansa en revisión de código. Y es
justamente el invariante cuyo fallo se traduce en vender stock que no existe.

**Cómo se cierra.** Un IT con Testcontainers: N hilos haciendo checkout del mismo producto
con `on_hand` conocido, y assert de que las reservas confirmadas nunca superan `on_hand` y de
que los perdedores reciben `InsufficientStockException` (no un error de lock). Cubre de paso
que el orden ascendente de `productId` evita el deadlock, con dos productos cruzados.

---

## D-4 — El `FOR UPDATE` depende de una transacción que nada garantiza

**Severidad: media** · `arqui-order-ms`, `arqui-billing-ms`

`findByIdsLocking` / `findByIdLocking` (order-ms) y `JdbcInvoiceNumberSequence.next()`
(billing-ms) **solo funcionan dentro de una transacción**: sin ella el lock se libera al
terminar la sentencia y el `FOR UPDATE` es decorativo. Hoy esa condición se expresa con un
**comentario** en el javadoc, y en el caso de `RedeemCouponUseCaseImpl` y
`ResolveCouponRedemptionUseCaseImpl` con un comentario en `BeanConfiguration` ("se invoca
DENTRO de la tx del checkout").

**Por qué importa.** Un caso de uso nuevo que llame a esos métodos sin proxy transaccional
**compila, arranca y pasa los tests unitarios**. El fallo solo aparece bajo carga, como
sobreventa intermitente o como un hueco en la numeración de facturas. Es el peor perfil de
bug posible: silencioso, no determinista y en producción.

**Cómo se cierra.** Tres líneas al entrar en cada método que toma lock:

```java
if (!TransactionSynchronizationManager.isActualTransactionActive()) {
    throw new IllegalStateException("findByIdsLocking exige transacción activa: el FOR UPDATE no serializa nada sin ella");
}
```

Convierte un comentario en una garantía, y el fallo pasa de silencioso en producción a
inmediato en el primer test que lo toque.

---

## D-5 — El `save()` del agregado `StockItem` reescribe todas las reservas

**Severidad: media** · `arqui-order-ms`

`StockItemEntity` mapea las reservas como `@MappedCollection`. El `save()` de Spring Data JDBC
sobre un agregado con colección hace **DELETE + INSERT de todos los hijos**, no un INSERT
incremental. Y el checkout llama a `save()` **una vez por línea física**.

**Por qué importa.** Un producto en campaña con 3.000 reservas activas reescribe 3.000 filas
cada vez que alguien reserva una unidad — **dentro del lock pesimista**, es decir, alargando
justo la sección crítica que la decisión 5 quería mantener corta. Con volumen bajo no se
nota; el día de la campaña que motivó la decisión, sí. Es una deuda que solo se manifiesta
cuando más caro sale.

**Cómo se cierra.** Sacar `stock_reservation` del agregado: `StockItem` queda como raíz plana
(`product_id`, `on_hand`, `version`) y las reservas se escriben con INSERT/UPDATE directos
desde el adapter. El dominio sigue calculando `disponible` con las reservas cargadas — cambia
cómo se persisten, no la invariante. Medir antes: si el p99 del checkout aguanta, esto puede
esperar; lo que no debe pasar es que llegue la campaña sin haberlo medido.

---

## D-6 — catalog-ms fuera de la plataforma común

**Severidad: media** · `arqui-catalog-ms`

- No adopta el **BOM** de `arqui-platform` (declara `spring-boot.version` 4.0.6 por su cuenta,
  mientras el resto va por el BOM).
- No adopta **`arqui-security-starter`** (fase 6 lo desplegó en los otros 4 micros).
- **Sin observabilidad**: es el único de los 6 servicios sin las 3 señales LGTM
  (ver [observability.md](observability.md)).

**Por qué importa.** Es el agujero del waterfall de trazas: cualquier flujo que lo atraviese
pierde la correlación. Y una versión de Boot divergente significa que una subida del BOM no
lo cubre — se descubre cuando algo se rompe, no cuando se decide.

**Cómo se cierra.** Adoptar el BOM y el starter siguiendo
[arqui-platform/README.md](../arqui-platform/README.md), y luego la instrumentación según
[observability.md](observability.md). El orden importa: primero el BOM (alinea versiones),
después el starter, después las señales.

---

## D-7 — Dos micros sin enforcement arquitectónico

**Severidad: media** · `arqui-user-ms`, `arqui-notification-ms`

product-ms, order-ms, billing-ms y catalog-ms tienen `ArchitectureTest` con ArchUnit
(dominio Java puro, application sin framework, fronteras de paquete). **user-ms y
notification-ms no tienen ninguno.**

**Por qué importa.** No es teórico: [D-1](#d-1--notification-ms-no-cumple-la-convención-de-capa-de-aplicación)
es exactamente la desviación que un `ArchitectureTest` habría bloqueado en el primer commit,
y que en su lugar lleva meses en `main`. Sin el test, la convención es folclore.

**Cómo se cierra.** Copiar el de
[order-ms](../arqui-order-ms/arqui-order-ms-boot/src/test/java/com/arqui/order/boot/architecture/ArchitectureTest.java)
y ajustar paquetes. En notification-ms el test **fallará** hasta que D-1 esté resuelto — ese
es el orden correcto: primero el test que documenta la regla, luego el arreglo.

---

## D-9 — Dos APIs distintas para el mismo SQL a mano

**Severidad: baja** · `arqui-billing-ms`

billing-ms usa **`JdbcClient`** (`JdbcInvoiceNumberSequence`, `JdbcProcessedEventRepository`);
los otros 13 adapters del monorepo usan `NamedParameterJdbcTemplate`.

**Por qué importa.** Poco, en honestidad: `JdbcClient` es la API moderna y objetivamente más
legible: es hacia donde debería converger el monorepo, no al revés. El coste real es que hoy
hay dos formas de hacer lo mismo y ninguna documentada como preferente, así que el próximo
adapter elige a cara o cruz.

**Cómo se cierra.** Decidir `JdbcClient` como preferente para adapters **nuevos**, anotarlo en
[conventions.md](conventions.md) junto al resto del criterio de persistencia, y **no** migrar
los 13 existentes — una migración masiva sin cambio de comportamiento es riesgo puro a cambio
de estética.

---

## D-10 — La identidad de `StockMovement` la asigna el adapter

**Severidad: baja** · `arqui-order-ms`

La regla del monorepo es que **la identidad se genera en el dominio** (UUIDv7 vía
`uuid-creator`), nunca en la BD ni en el adapter. Se cumple en los 9 VOs de identidad
(`OrderId`, `ProductId`, `InvoiceId`…) sin una sola excepción — y en `StockMovement` no.

`StockMovement` **es una clase de dominio** (`com.arqui.order.domain.stock.StockMovement`), el
agregado la produce (`pullMovements()`), pero su `id` lo genera
[JdbcStockMovementRepository](../arqui-order-ms/arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-persistence-jdbc/src/main/java/com/arqui/order/infrastructure/persistence/stock/adapter/JdbcStockMovementRepository.java)
en el `INSERT`. No lleva VO de identidad.

**Por qué es defendible hoy.** Es el libro append-only (I-11): un movimiento es un evento
inmutable, nadie lo referencia por id desde el dominio y el `id` es PK puramente técnica.
Distinto del caso de la `outbox` o `payment_event`, que **no** son clases de dominio y por
tanto no entran en la regla.

**Por qué merece estar aquí.** El día que haga falta referenciar un movimiento concreto —una
corrección de inventario, un asiento contable, una traza de auditoría que apunte a él— el id
no existe hasta después de persistir, y el dominio no puede construir esa referencia. Se
arregla entonces con un cambio que toca dominio, mapper, adapter y migración a la vez;
hacerlo ahora cuesta un record de 10 líneas.

**Cómo se cierra.** `StockMovementId` como los demás (record + `newId()` con
`UuidCreator.getTimeOrderedEpoch()`), campo en `StockMovement`, y el adapter deja de generar
nada. La columna `id` de `stock_movement` ya existe y ya es UUID: no hace falta migración de
datos.

**Decisión consciente alternativa:** si se acepta que el movimiento nunca será referenciable,
vale con dejarlo — pero entonces **escríbelo** en el javadoc de `StockMovement` como decisión,
no como omisión, y cierra esta entrada.

---

## D-11 — El orden de la outbox depende de que el id sea UUIDv7

**Severidad: media** · `arqui-product-ms`, `arqui-order-ms`

Los dos relays leen la outbox con `ORDER BY id`
([OutboxRelay:37](../arqui-product-ms/arqui-product-ms-infrastructure/arqui-product-ms-infrastructure-messaging/src/main/java/com/arqui/product/infrastructure/messaging/outbox/OutboxRelay.java),
`OrderOutboxRelay:35`). Eso ordena **solo** porque el id de la fila es UUIDv7 y sus 48 primeros
bits son un timestamp. El orden de publicación no es una garantía del esquema: es un efecto
lateral del formato de la clave.

**Por qué importa.**

1. **La convención de identidad cambió** (2026-08-09): los agregados nuevos usan UUID v4 del JDK
   → [§9.1](hexagonal-microservices-conventions.md#91-identificadores-uuid-v4-del-jdk-generado-en-el-dominio).
   Un micro nuevo que copie este relay tendrá `ORDER BY` sobre un valor aleatorio y publicará los
   eventos de un mismo agregado en orden arbitrario. Kafka no lo salva: la clave por `aggregateId`
   garantiza la partición, no el orden de producción.
2. **Ni siquiera con v7 es correcto del todo**: `UuidCreator.getTimeOrderedEpoch()` no es
   monotónico dentro del mismo milisegundo (la parte aleatoria se regenera en cada llamada), así
   que dos filas insertadas en el mismo milisegundo ordenan al azar. Hoy el riesgo es bajo porque
   cada operación de product-ms emite un único evento; en order-ms hay que comprobarlo.

**Cómo NO se cierra.** Ordenando por `created_at` u `occurred_on`. `now()` en Postgres es el
instante de inicio de la transacción, así que todas las filas de una misma transacción empatan; y
bajo concurrencia el orden de los timestamps no es el orden de los commits, de modo que un relay
con cursor temporal se salta filas.

**Cómo se cierra.** Columna monotónica del motor y ordenar por ella:

```sql
ALTER TABLE outbox ADD COLUMN seq BIGINT GENERATED ALWAYS AS IDENTITY;
```

Cambiar `ORDER BY id` → `ORDER BY seq` en los dos relays y el índice parcial
`idx_outbox_pending` para que lo cubra. Sin migración de datos: las filas ya publicadas no se
releen.

---

## D-12 — Las reglas ArchUnit de naming no enforcean lo que dicen

**Severidad: media** · `arqui-product-ms`, `arqui-order-ms`, `arqui-billing-ms`

Los tres micros de referencia tienen un test llamado `persistenceAdaptersAreNamedWithTechnologyFirst()`
y los tres seleccionan las clases a validar de una forma distinta. Ninguna de las tres cubre lo que
el nombre del test promete:

| Micro | Cómo selecciona | Agujero |
|---|---|---|
| product-ms | `implement(ProductRepository.class).or().implement(MasterdataReplicaRepository.class)` | Enumera los puertos **a mano**: cada puerto nuevo nace fuera de la regla hasta que alguien edite el test |
| order-ms | `haveSimpleNameEndingWith("Repository")` | **Tautológico**: solo mira clases que ya terminan en `Repository`, así que un adaptador mal nombrado no es seleccionado y la regla no puede fallar |
| billing-ms | `resideInAPackage("…persistence.adapter..")` | Un adaptador colocado fuera de ese paquete escapa |

**Por qué importa.** Una regla que pasa en verde sin comprobar lo que dice comprobar es peor que no
tenerla: da confianza falsa. La prueba está en que `MockBankAdapter` convivió con la regla de
order-ms sin que ningún test se quejara — no terminaba en `Repository`, así que era invisible.

**Cómo se cierra.** Keyear por el **puerto**, no por el nombre ni por la ubicación del adaptador.
Toda clase de infraestructura que implemente una interfaz de `..application.port.out..` está
sujeta a la regla, se llame como se llame y esté donde esté:

```java
classes().that().resideInAPackage("..infrastructure..")
         .and().areNotInterfaces()
         .and().implement(resideInAPackage("..application.port.out.."))
         .should().haveSimpleNameStartingWith("Jdbc")
         .orShould().haveSimpleNameStartingWith("Redis")
         .orShould().haveSimpleNameStartingWith("Outbox")
         // … prefijos de tecnología admitidos en este micro
         .because("adapter de salida = <Tecnología><NombrePuerto> (§5)");
```

Conviene añadir además la regla que hoy no existe en ninguno de los tres: **ningún puerto de
`..application.port.out..` lleva sufijo `Port` ni nombre de tecnología**
([§6.2 regla 8](hexagonal-microservices-conventions.md#62-reglas-de-código)).

**Verificación de que la regla nueva sirve**: debe fallar si se revierte el renombrado de
`MockBankPaymentGateway` a `MockBankAdapter`. Si pasa en verde con ese nombre, la regla sigue
teniendo el agujero.

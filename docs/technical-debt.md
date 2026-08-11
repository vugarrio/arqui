# Deuda técnica — Monorepo `arqui`

Registro único de lo que sabemos que está mal o incompleto, con **por qué importa** y **cómo
se cierra**. No es un backlog de mejoras ni una lista de deseos: aquí solo entra lo que ya
tiene un coste real o lo tendrá bajo carga.

- **Última revisión:** 2026-08-12 (D-5 cerrada: `StockItem` pasa a raíz plana, reservas por
  INSERT/UPDATE directo. D-9 cerrada: `JdbcClient` preferente documentado y adoptado en los
  11 adapters mecánicos; los 2 que escriben por lotes se quedan en
  `NamedParameterJdbcTemplate.batchUpdate`, excepción nombrada en conventions.md. D-10 cerrada:
  `StockMovementId` en el dominio, y §9.1 vuelve a UUIDv7 como regla única del monorepo. D-1
  cerrada: notification-ms sin Spring ni Lombok más allá de `@Slf4j` en `application`, los 7
  use cases pasan a `@Bean` en `bootstrap` sin `transactional(...)` — hay I/O externo entre
  saves, envolverlo sería el antipatrón —, `SseConnection` propio sin `SseEmitter` en el
  puerto, y los 8 puertos + 9 adaptadores renombrados a la convención `<Tecnología><Puerto>`).
- **Regla:** una deuda que se **cierra** (el problema deja de existir) **se borra de aquí**, no
  se marca como hecha. El histórico lo da git. Los identificadores **no se reutilizan ni se
  renumeran**: un hueco en la serie (hoy falta D-8) significa que esa deuda se cerró.
- **Aparcada ≠ cerrada.** Una deuda cuyo arreglo se descarta conscientemente **sigue aquí**,
  marcada como aparcada y con el coste que se asume escrito: el problema no ha desaparecido,
  solo hemos decidido convivir con él. Borrarla haría creer que se resolvió. Hoy: D-6.
- **Toda entrada declara por qué sigue abierta** (columna del índice), y la respuesta honesta
  suele ser una de tres: *alcance* (es grande), *bloqueo* (depende de otra), o *decisión* (no
  se va a hacer). "Falta tiempo" no es un motivo — si nadie lo ha escrito todavía y no hay
  bloqueo, eso es lo que hay que poner.
- Lo que ya está decidido y documentado **no** es deuda: el criterio vive en
  [conventions.md](conventions.md) y [architecture.md](architecture.md).

## Índice por severidad

| # | Deuda | Micro(s) | Severidad | Por qué sigue abierta |
|---|---|---|---|---|
| [D-3](#d-3--el-invariante-de-stock-i-7-no-está-probado-bajo-concurrencia) | I-7 sin test de contención real | order-ms | **Alta** | **Nadie lo ha escrito todavía.** Sin bloqueo ni dependencia: es un IT con Testcontainers (N hilos, mismo producto). La garantía sigue descansando en revisión de código |
| [D-6](#d-6--catalog-ms-fuera-de-la-plataforma-común) | Sin BOM, sin security-starter, sin observabilidad | catalog-ms | Media | **APARCADA — decisión, no pendiente.** Es un micro **externo**, no lo mantenemos nosotros y de momento no se adapta al estándar de arqui (2026-08-11). El coste se asume, no se resuelve |
| [D-7](#d-7--dos-micros-sin-enforcement-arquitectónico) | Sin `ArchitectureTest` (ArchUnit) | user-ms, notification-ms | Media | **Nadie lo ha escrito todavía.** Sin bloqueo en ninguno de los dos micros (D-1 se cerró): copiar el de order-ms y ajustar paquetes |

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

## D-6 — catalog-ms fuera de la plataforma común

**Severidad: media** · `arqui-catalog-ms` · **APARCADA (2026-08-11): no se va a adaptar**

> **Decisión.** catalog-ms es un **microservicio externo**: no es de los 5 propios, no lo
> mantenemos nosotros y **de momento no se adapta al estándar de arqui**. No se toca — ni el
> BOM, ni el starter, ni la instrumentación. Esta entrada se queda aquí, y no se borra como
> las deudas cerradas, porque **el coste sigue existiendo**: lo que cambia es que se asume, no
> que se haya resuelto. Mismo criterio que ya aplican
> [liquibase.md](liquibase.md) y [architecture.md](architecture.md#optimistic-locking-por-micro).

Lo que queda fuera de la plataforma:

- No adopta el **BOM** de `arqui-platform` (declara `spring-boot.version` 4.0.6 por su cuenta,
  mientras el resto va por el BOM).
- No adopta **`arqui-security-starter`** (fase 6 lo desplegó en los otros 4 micros).
- **Sin observabilidad**: es el único de los 6 servicios sin las 3 señales LGTM
  (ver [observability.md](observability.md)).

**Qué nos cuesta mientras siga así** (esto no desaparece por haberlo decidido):

- Es el agujero del waterfall de trazas: cualquier flujo que lo atraviese pierde la
  correlación. Es un límite conocido del diagnóstico, no una sorpresa que descubrir en una
  incidencia.
- Una subida del BOM **no lo cubre**. Cuando se toque la versión de Boot del monorepo, hay que
  comprobar a mano que catalog-ms sigue interoperando; no lo avisa la build.

**Si algún día se reabre**, el orden es: primero el BOM (alinea versiones), después el starter,
después las señales según [observability.md](observability.md), siguiendo
[arqui-platform/README.md](../arqui-platform/README.md). Y antes de nada, confirmar que la
propiedad del micro ha cambiado — mientras siga siendo externo, esto no se ejecuta.

---

## D-7 — Dos micros sin enforcement arquitectónico

**Severidad: media** · `arqui-user-ms`, `arqui-notification-ms`

product-ms, order-ms, billing-ms y catalog-ms tienen `ArchitectureTest` con ArchUnit
(dominio Java puro, application sin framework, fronteras de paquete). **user-ms y
notification-ms no tienen ninguno.**

**Por qué importa.** No es teórico: notification-ms tuvo capa de aplicación con `@Service` y
un puerto tipado con `SseEmitter` de Spring Web MVC durante meses en `main` (cerrado
2026-08-12) — exactamente la desviación que un `ArchitectureTest` habría bloqueado en el
primer commit. Sin el test, la convención es folclore: nada impide que vuelva a colarse.

**Cómo se cierra.** Copiar el de
[order-ms](../arqui-order-ms/arqui-order-ms-bootstrap/src/test/java/com/arqui/order/bootstrap/architecture/ArchitectureTest.java)
y ajustar paquetes, en ambos micros. Ya no hay bloqueo en notification-ms: la capa de
aplicación es Spring-free y el naming de puertos/adapters está alineado, así que el test
debería pasar en verde desde el primer commit — lo que queda es escribirlo.


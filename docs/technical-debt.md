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
  puerto, y los 8 puertos + 9 adaptadores renombrados a la convención `<Tecnología><Puerto>`.
  D-3 cerrada: `StockInvariantConcurrencyIT` — N checkouts concurrentes contra el mismo
  producto nunca sobrevenden y los perdedores reciben `InsufficientStockException`, no un
  error de lock; y dos productos cruzados bajo checkouts concurrentes no producen deadlock.
  D-7 cerrada: `ArchitectureTest` en user-ms (7 reglas — sin las 3 de naming de tecnología,
  desviación deliberada y documentada en §0/§5, no un hueco) y en notification-ms (9 reglas,
  paridad con product-ms/order-ms/billing-ms); de paso, `NotificationPersistenceRepository`
  → `SpringDataNotificationRepository`, hallazgo nuevo que el propio test sacó a la luz).
  **D-13 cerrada:** los 7 módulos raíz propios (user, notification, order, product, billing,
  gateway, platform) migrados a `groupId` plano `es.ugarrio.arqui` + paquete
  `es.ugarrio.arqui.<contexto>` — incluye el caso grave (`com.empresa.notification`, dominio de
  una organización ajena) y revoca `com.arqui.<contexto>` (convención objetivo anterior, fijada
  en el design.md de product-ms y heredada por order-ms/billing-ms/platform, incorrecta por
  presuponer la propiedad de `arqui.com`). 541 `.java` reubicados, `ArchitectureTest` de cada
  micro actualizado en el mismo commit, y las referencias cruzadas a `arqui-platform-bom`/
  `arqui-security-starter` corregidas en los 4 micros que los consumen. `catalog-ms` fuera de
  alcance (D-6). Tabla final en
  [conventions.md](conventions.md#coordenadas-maven-y-raíces-de-paquete). Se descartó, por
  estética pura contra ~1000 ocurrencias, el rename de los `artifactId` `-ms` → `-service`.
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
| [D-6](#d-6--catalog-ms-fuera-de-la-plataforma-común) | Sin BOM, sin security-starter, sin observabilidad | catalog-ms | Media | **APARCADA — decisión, no pendiente.** Es un micro **externo**, no lo mantenemos nosotros y de momento no se adapta al estándar de arqui (2026-08-11). El coste se asume, no se resuelve |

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

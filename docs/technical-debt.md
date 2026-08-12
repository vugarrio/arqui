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
  **D-13 abierta**: se fija `es.ugarrio.arqui` como `groupId` único y `es.ugarrio.arqui.<contexto>`
  como raíz de paquete, y se **revoca** `com.arqui.<contexto>` (decidida en el design.md de
  product-ms, fase 1, y heredada por order-ms y billing-ms) porque el reverse-DNS presuponía la
  propiedad de `arqui.com`. Se descarta de paso, por estética pura contra ~1000 ocurrencias, el
  rename de los `artifactId` `-ms` → `-service`.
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
| [D-13](#d-13--coordenadas-maven-y-raíces-de-paquete-sin-unificar) | `groupId` y paquete no siguen la convención `es.ugarrio.arqui` | los 6 propios + platform | Media | **Alcance.** El `groupId` son 8 ficheros, pero el paquete son 541 `.java` + los `ArchitectureTest` + el component scan. Se cierra por micro, no en bloque |
| [D-6](#d-6--catalog-ms-fuera-de-la-plataforma-común) | Sin BOM, sin security-starter, sin observabilidad | catalog-ms | Media | **APARCADA — decisión, no pendiente.** Es un micro **externo**, no lo mantenemos nosotros y de momento no se adapta al estándar de arqui (2026-08-11). El coste se asume, no se resuelve |

---

## D-13 — Coordenadas Maven y raíces de paquete sin unificar

**Severidad: media** · los 6 micros propios + `platform`

La convención está decidida y escrita en
[conventions.md](conventions.md#coordenadas-maven-y-raíces-de-paquete): `groupId` =
`es.ugarrio.arqui` (plano), paquete = `es.ugarrio.arqui.<contexto>`. **Hoy no la cumple ningún
módulo**, en tres grados distintos de gravedad:

| Micro | Estado actual | Gravedad |
|---|---|---|
| `notification-ms` | `com.empresa.notification` | **Alta** — `empresa` es el dominio de una organización real y ajena al proyecto |
| `user-ms`, `gateway` | `com.empresa.*` | Media — placeholder genérico, no identifica a nadie |
| `product-ms`, `order-ms`, `billing-ms`, `platform` | `com.arqui.*` | Baja — era la convención objetivo anterior, revocada el 2026-08-12 por presuponer la propiedad de `arqui.com` |

**`catalog-ms` (`io.github.icesoft`) queda fuera de esta deuda**: es el caso más llamativo
(dominio de un repo GitHub personal), pero el micro entero está aparcado por
[D-6](#d-6--catalog-ms-fuera-de-la-plataforma-común) — es externo y no lo mantenemos. Si D-6 se
reabre, esta migración entra en el mismo paquete de trabajo.

### Estado objetivo (los 6 propios + `platform`; `catalog-ms` no entra, es de otra empresa)

`artifactId` no cambia — ya es consistente en los 6. Lo que cambia es `groupId` (pasa a ser
plano e igual en todos), `<name>` (hoy duplica el `artifactId`, pasa a prosa legible — visible
en el banner de arranque, ver más abajo) y el paquete Java (mismo valor que el `groupId`, con
el contexto añadido para que los 6 no colisionen en el mismo namespace):

| Microservicio | `groupId` | `artifactId` (sin cambio) | `<name>` | Paquete base |
|---|---|---|---|---|
| Usuarios | `es.ugarrio.arqui` | `arqui-user-ms` | Arqui User Service | `es.ugarrio.arqui.user` |
| Notificaciones | `es.ugarrio.arqui` | `arqui-notification-ms` | Arqui Notification Service | `es.ugarrio.arqui.notification` |
| Pedidos | `es.ugarrio.arqui` | `arqui-order-ms` | Arqui Order Service | `es.ugarrio.arqui.order` |
| Producto | `es.ugarrio.arqui` | `arqui-product-ms` | Arqui Product Service | `es.ugarrio.arqui.product` |
| Facturación | `es.ugarrio.arqui` | `arqui-billing-ms` | Arqui Billing Service | `es.ugarrio.arqui.billing` |
| Gateway | `es.ugarrio.arqui` | `arqui-gateway` | Arqui API Gateway | `es.ugarrio.arqui.gateway` |
| Plataforma (BOM + starters) | `es.ugarrio.arqui` | `arqui-platform` | Arqui Platform | `es.ugarrio.arqui.platform` |

> El `<name>` legible ya está en producción de forma parcial: cada micro imprime un banner
> ASCII propio al arrancar (`src/main/resources/banner.txt`, filtrado por Maven) con este mismo
> nombre y la versión real — ver `arqui-<micro>/[arqui-<micro>-bootstrap/]src/main/resources/banner.txt`.
> El paquete Java de la tabla es el objetivo de D-13; hasta que se ejecute la migración, cada
> micro sigue en su raíz actual (tabla de arriba).

**Qué nos cuesta mientras siga así:**

- `notification-ms` sugiere, a quien lo lea sin contexto, que el código pertenece o se publicó
  bajo el namespace de una consultora externa. Es el único coste de los tres que no es interno.
- Cuatro raíces conviviendo obliga a la regla "respeta la raíz del micro donde trabajas" en vez
  de una convención única — fricción permanente para quien toca varios micros, y una decisión
  más que tomar en cada fichero nuevo.

**El coste no está donde parece.** Conviene separarlo antes de planificar:

| Paso | Alcance | Riesgo |
|---|---|---|
| `groupId` + `<name>` legible en los `pom.xml` | 8 ficheros | Nulo — se puede hacer ya, aislado |
| Paquete Java | **541 `.java`** en 6 micros (order-ms solo: 227) | Medio — ver los dos puntos de abajo |
| `artifactId` `-ms` → `-service` | ~1000 ocurrencias | **No se hace.** Decisión, no pendiente: estética pura, ver conventions.md |

**Cómo se cierra** — un commit por micro (`refactor(deuda): D-13, <micro>`), nunca en bloque:

1. `groupId` y `<name>` de los 8 `pom.xml` primero, en su propio commit. Es independiente del
   paquete y deja el repo consistente aunque la migración de paquetes tarde semanas.
2. Refactor de paquete por micro, en orden de dependencia: `domain` → `application` →
   `infrastructure` → `bootstrap`.
3. Actualizar el `ArchitectureTest` del micro en el **mismo** commit: las reglas ArchUnit
   referencian el paquete base y, si no se actualiza, **dejan de aplicar en silencio — no
   fallan**. Es el punto que convierte este refactor en peligroso y no solo tedioso.
4. Verificar que ningún evento Kafka (Outbox) serializa el FQCN en su schema. Si lo hace, es un
   cambio de contrato entre micros, no solo de código: hay que versionar el schema.
5. Orden sugerido: `notification-ms` (el grave) → `user-ms` + `gateway` (mismo origen) →
   `product-ms`, `order-ms`, `billing-ms`, `platform` (cosméticos, se pueden diferir).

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

# Diseño técnico — product-ms (fase 1 tienda)

> **Salida de arch21.** Entrada: [analysis.md](analysis.md) (dominio e invariantes),
> [../../docs/design-drivers.md](../../docs/design-drivers.md) (requisitos duros),
> [../../docs/architecture.md](../../docs/architecture.md) (topología tienda),
> [../../docs/conventions.md](../../docs/conventions.md) (reglas comunes).
>
> Los módulos `domain` (modelo puro) y `application` (ports + casos de uso) ya están
> implementados como parte de este diseño (territorio del arquitecto: dominio y sus
> fronteras). `infrastructure` y `bootstrap` son esqueleto de POMs: territorio del dev,
> siguiendo este documento.

---

## 1. Estructura de módulos: multi-módulo (salida de `decision-tree`)

> **Evolución 2026-07-11 (decisión PO)**: `infrastructure` pasó de módulo plano a POM
> agregador con un submódulo por adapter (`-persistence`, `-messaging`, `-rest`), alineado
> con el resto del monorepo. Los paquetes Java no cambiaron. Convención en
> [conventions.md](../../docs/conventions.md); el diagrama de abajo refleja el diseño
> original de fase 1.

Recorrido del árbol:

```
¿Casos de uso?  7 (UC-01..UC-07) ................ más de 5 → sigo
¿Personas?      realidad 1 dev, pero design-drivers.md manda
                juzgar contra la premisa "equipos por dominio" ... 3+ → sigo
¿Lógica rica?   I-3 (transiciones restringidas), I-5 (físico vs
                digital), I-7 (historial sin huecos/solapes),
                4 domain events vía Outbox ................. SÍ → MULTI-MÓDULO
```

**Decisión: multi-módulo.** Con la grieta dicha en voz alta: contra la realidad de 1 dev,
el árbol saldría por "single module + ArchUnit". Lo que decide es:

1. **design-drivers.md es explícito**: las decisiones se evalúan contra la premisa de
   equipos por dominio, no contra el dev único. Cambiar eso es cambiar el documento.
2. **La lógica es rica de verdad, no CRUD disfrazado**: I-3, I-5 e I-7 son invariantes que
   un `@Entity` anémico rompe en la primera prisa. Dominio Java puro = el compilador es la
   policía.
3. **Consistencia del monorepo** (argumento de apoyo, no dogma): los 3 micros existentes
   son multi-módulo; el tooling (ArchUnit de qa, `start-all.sh`, estructura de docs) asume
   esa forma.

**Coste aceptado:** 5 POMs en vez de 1, build +20-50 % sin caché, ceremonia al mover código
entre capas. **ArchUnit se mantiene además** (lo exige design-drivers): vigila fronteras que
el compilador no ve (naming de ports, aislamiento de paquetes dentro de infrastructure).

```
arqui-product-ms/
├── arqui-product-ms-domain/          ← Java 25 PURO: SOLO modelo + eventos + excepciones (+ uuid-creator)
├── arqui-product-ms-application/     ← ports (in/out) + casos de uso; depende SOLO de domain
├── arqui-product-ms-infrastructure/  ← adapters: REST (codegen), JDBC, outbox relay, consumer masterdata
└── arqui-product-ms-bootstrap/       ← único JAR ejecutable, config (BeanConfiguration), Liquibase
```

Infrastructure va **plano** (un módulo, paquetes `rest/`, `persistence/`, `messaging/`),
no partido en submódulos como hizo notification-ms: con 3 adapters y fase 1, partirlo es
overhead de POMs sin frontera de equipo que lo justifique. Si el módulo crece hasta
estorbar, se parte entonces.

## 2. Raíz de paquete: `com.arqui.product`

> **REVOCADO el 2026-08-12 — esta sección ya no fija la convención del monorepo.** Se decidió
> aquí, en fase 1, y la heredaron order-ms y billing-ms; la convención vigente es ahora
> `groupId` = `es.ugarrio.arqui` (plano) y paquete = `es.ugarrio.arqui.<contexto>`, definida en
> [conventions.md](../../docs/conventions.md#coordenadas-maven-y-raíces-de-paquete). El párrafo
> de abajo se conserva como registro de por qué se eligió `com.arqui` y qué argumento resultó
> flojo: **el reverse-DNS debe salir de un dominio que se controla** (`ugarrio.es`), y "nada se
> publica a Maven Central" justifica que la colisión no duela, no que la coordenada sea correcta.
> La migración es [D-13](../../docs/technical-debt.md#d-13--coordenadas-maven-y-raíces-de-paquete-sin-unificar);
> hasta que se ejecute, el código nuevo de este micro sigue en `com.arqui.product`.

Las tres raíces existentes son historia, no convención (`com.empresa.user`,
`io.github.icesoft`, `com.empresa.notification`). Para un micro nuevo elijo la que quiero
que sea **la convención objetivo del monorepo**: `com.arqui.<contexto>`.

- `arqui` es el nombre real del monorepo — el paquete dice de dónde es el código.
- Nada se publica a Maven Central: el riesgo teórico de colisión reverse-DNS de un dominio
  no poseído es irrelevante aquí; la alternativa "honesta" (`io.github.vugarrio.product`)
  ata el código a una cuenta personal y es más larga sin aportar nada.
- order-ms (fase 2) debería seguir `com.arqui.order`. Los micros viejos NO se migran
  (conventions.md: la unificación sería una tarea aparte).

GroupId Maven: `com.arqui.product`. ArtifactIds: `arqui-product-ms[-domain|...]`.

## 3. Diseño del dominio

### 3.1 Agregado `Product`

Un solo agregado (confirmado del análisis: el precio no es agregado propio; las réplicas de
masterdata son read models). Java 25 real donde protege invariantes; nada de ceremonia en
lo plano:

| Elemento | Forma | Por qué |
|---|---|---|
| `Product` | clase mutable con factorías estáticas (`createDraft`, `reconstitute`) y métodos de negocio | root con ciclo de vida; un record inmutable aquí sería ceremonia que complica la reconstitución desde persistencia |
| `ProductId` | record UUID v7 (uuid-creator, como notification-ms) | identidad técnica, time-ordered para índices |
| `Sku` | record con validación en compact constructor (patrón, mayúsculas, inmutable) | I-2: identidad comercial con formato |
| `Money` | record (importe, moneda) — importe > 0, escala ≤ 2, moneda soportada (EUR fase 1, A-1) | I-1 es invariante real; en este contexto Money = precio de venta, el `> 0` va dentro |
| `ProductStatus` | **sealed interface** `Draft \| Published(publishedAt) \| Discontinued(at, reason)` | los estados llevan datos distintos y las transiciones se resuelven con `switch` exhaustivo: añadir un estado en fase 2-3 (SUSPENDIDO) rompe la compilación en cada transición — exactamente lo que queremos |
| `ProductType` | enum `PHYSICAL \| DIGITAL` | plano, sin datos: un enum basta, sealed sería ceremonia |
| `MasterdataRefs` | record (categoryId, brandId, taxRateId como `String` no vacíos) | ids opacos de catalog-ms: su tipo real aún no existe (masterdata es trabajo nuevo allí); `String` no apuesta |
| `DigitalAssetRef` | record no vacío | I-5 |
| `PricePeriod` | record (money, validFrom, validTo, reason, changedBy) | historial dentro de la frontera del agregado |

**I-7 por construcción**, no por validación: `changePrice` cierra la vigencia anterior con
el mismo instante que abre la nueva. No puede haber huecos ni solapes porque no existe API
para crearlos — el historial solo crece por ese método.

**Validación blanda/estricta (I-6)**: el agregado no consulta BD. La application resuelve
las referencias contra la réplica local (port out `MasterdataReplicaRepository`) y pasa un
`MasterdataVerification` (record de 3 booleanos) a `publish(...)`. En borrador el resultado
se usa solo para avisos; al publicar, cualquier `false` va a la lista de carencias de
`ProductNotPublishableException`. El dominio queda 100 % testeable sin mocks de repositorio.

### 3.2 Eventos de dominio

`sealed interface ProductEvent permits ProductPublished, ProductUpdated, PriceChanged,
ProductDiscontinued` — records. El agregado los acumula y la application los extrae con
`pullDomainEvents()` para entregarlos al port out `ProductEventPublisher` **en la misma
transacción** (que el adapter materializa como fila de outbox).

`ProductPublished` y `ProductUpdated` llevan `ProductSnapshot` (record con la ficha
completa + precio): event-carried state transfer, el consumidor reemplaza, no parchea.
Solo ids de masterdata, nunca expandidos (regla del análisis).

El evento interno "ProductoCreadoEnBorrador" del Event Storming **no se modela**: no tiene
consumidor interno hoy; sería un record muerto. Si aparece la necesidad (auditoría CMS), se
añade.

### 3.3 Decisiones abiertas del analista — resueltas

| # | Decisión | Resolución |
|---|---|---|
| 1 | Multi vs single module | **Multi-módulo** (sección 1) |
| 2 | ¿`ProductCreated` → `ProductPublished`? | **Sí, se renombra a `ProductPublished`.** El evento se emite en la primera publicación; llamarlo "Created" es mentir al siguiente dev para siempre, y hoy el cambio cuesta cero (sin consumidores). ⚠️ Requiere tocar la mención en `docs/architecture.md` (línea "Publica `ProductCreated/Updated`") — pendiente anotado, no lo piso desde aquí sin revisión. |
| 3 | Formato/versionado de eventos | **JSON + envelope versionado, con JSON Schema en el repo como contrato** (sección 4.2). Avro/Schema Registry se reevalúa en fase 2 cuando order-ms consuma de verdad: montar un Registry hoy para un topic sin consumidores es coste sin retorno; el envelope con `schemaVersion` deja la puerta abierta. |
| 4 | Contract testing | **Fase 1, productor sin consumidores:** los JSON Schema viven en `arqui-product-ms/contracts/` y un test del productor valida cada payload emitido contra su schema (el contrato es ejecutable, no un doc). **Fase 2:** cuando exista order-ms, contract testing consumidor-productor con Pact (los pactos como ficheros en el monorepo bastan; un broker para 1 dev es infraestructura sin cliente). |
| 5 | ¿API única o contrato separado CMS/web? | **Un solo `openapi.yaml`, seguridad por operación** (sección 5). La protección contra fugas de borradores no se fía a un `if` en el controller: son **dos ports in distintos** (`SearchProductsUseCase` CMS vs `SearchPublishedProductsUseCase` web) — el caso de uso público no sabe listar borradores. |

Naming definitivo del contrato de eventos: **`ProductPublished`, `ProductUpdated`,
`PriceChanged`, `ProductDiscontinued`**.

## 4. Puertos y Outbox

### 4.1 Ports (naming estricto de conventions.md — viven en el módulo **application**)

**Decisión de estructura (aprobada por el PO): estilo arqui-user-ms.** El módulo domain es
SOLO modelo puro + eventos + excepciones; **application define sus propias fronteras**:
`application/port/in`, `application/port/out`, y los casos de uso organizados por feature
(`application/product/usecase`, `application/product/command`). Se rechaza expresamente el
estilo catalog-ms (ports/usecases dentro del módulo domain) y cualquier **mediator o bus de
comandos/queries**: los adapters invocan el port in directamente, sin dispatcher intermedio
— una indirección que en catalog-ms solo añadió curva de aprendizaje sin proteger nada.

```
com.arqui.product.application/
├── port/in/product/          (un port por caso de uso; el REST adapter los invoca directo)
│     CreateProductUseCase           UC-01 → ProductWithWarnings (aviso masterdata, I-6 blanda)
│     UpdateProductUseCase           UC-02 → ProductWithWarnings
│     PublishProductUseCase          UC-03
│     ChangePriceUseCase             UC-04
│     DiscontinueProductUseCase      UC-05
│     GetProductUseCase              UC-06 (ficha CMS, cualquier estado)
│     SearchProductsUseCase          UC-06 (listado CMS, filtros)
│     GetPublishedProductUseCase     UC-07 (ficha web: solo PUBLICADO por construcción)
│     SearchPublishedProductsUseCase UC-07 (listado web)
├── port/out/persistence/
│     ProductRepository              save / findById / findBySku / existsBySku / search
│     MasterdataReplicaRepository    verify(MasterdataRefs) → MasterdataVerification
├── port/out/messaging/
│     ProductEventPublisher          publish(List<ProductEvent>) — el adapter escribe outbox
├── product/command/                 records CreateProductCommand, UpdateProductCommand, …
├── product/result/                  ProductWithWarnings
├── product/usecase/                 XxxUseCaseImpl — orquestación fina, SIN @Service ni
│                                    @Transactional (los beans y la frontera transaccional
│                                    se declaran en bootstrap/BeanConfiguration, patrón user-ms)
└── common/                          PageResult<T>
```

- La **frontera transaccional es el caso de uso**: guardar agregado + escribir outbox van
  en la misma tx. Como los impl no llevan `@Transactional` (application sin Spring), bootstrap
  los declara como beans envueltos en el proxy transaccional — exactamente como user-ms.
- application depende **solo de domain**, `org.slf4j` (hitos INFO de negocio) y Lombok
  `@Slf4j` (decisión 2026-08-10) — nunca Spring ni el resto del framework: el POM es la prueba.

Adapters (territorio dev, en infrastructure): `JdbcProductRepository`,
`OutboxProductEventPublisher`, `JdbcMasterdataReplicaRepository`. Prohibido `Dao`,
`IXxxService` — ArchUnit lo vigilará. (`XxxUseCaseImpl` en application es el patrón
aprobado del monorepo — la prohibición de `Impl` de conventions.md aplica a *services*
anémicos tipo `ProductServiceImpl`, no al par port-in/implementación.)

### 4.2 Outbox

Tabla (del esquema lógico del análisis, DDL fino en Liquibase del dev):

```
outbox
  id UUID v7 (PK, time-ordered → el orden de inserción es el orden de publicación)
  aggregate_type ('Product') · aggregate_id (product_id)
  event_type ('ProductPublished'|...) · event_schema_version (int)
  payload (jsonb) · created_at · published_at (nullable)
```

- **Escritura**: `OutboxProductEventPublisher` inserta la fila en **la misma transacción**
  que el `save` del agregado (ambos adapters comparten la tx de la application).
- **Relay**: poller `@Scheduled` en infrastructure (single-threaded), lee
  `published_at IS NULL ORDER BY id`, publica en Kafka y marca `published_at` tras el ack.
  Semántica **at-least-once** — los consumidores ya son idempotentes por driver. CDC/Debezium
  queda descartado en fase 1: una pieza de infraestructura más para un volumen de eventos
  editorial (lo genera un gestor humano, no tráfico).
- **Orden por producto**: topic único **`arqui.product.events`** con
  **key = productId** → misma partición → Kafka garantiza el orden por agregado
  (Published → Updated* → PriceChanged* → Discontinued). Un topic por tipo de evento
  rompería ese orden: descartado.
- **Envelope** (lo añade el relay; el dominio no lo conoce):

```json
{
  "eventId": "uuid-v7",
  "eventType": "ProductPublished",
  "schemaVersion": 1,
  "occurredOn": "2026-07-06T10:00:00Z",
  "aggregateId": "product-uuid",
  "payload": { ...snapshot de negocio... }
}
```

- **Versionado**: `schemaVersion` entero por tipo de evento; cambios compatibles (campo
  opcional nuevo) no lo suben; cambios incompatibles lo suben y exigen consumidor tolerante
  a ambas versiones durante la transición. El schema de cada versión vive en
  `contracts/product-published.v1.schema.json`, etc., y es lo que valida el contract test.

## 5. API REST fase 1 (recursos; el YAML lo hace el agente de API)

Un contrato, dos superficies de seguridad. Base: `/api/products` (ya es la ruta prevista en
el gateway).

| Operación | Método y ruta | Seguridad | UC |
|---|---|---|---|
| Crear borrador | `POST /api/products` | rol admin | UC-01 |
| Editar ficha | `PUT /api/products/{id}` | rol admin | UC-02 |
| Publicar | `POST /api/products/{id}/publish` | rol admin | UC-03 |
| Cambiar precio | `POST /api/products/{id}/price-changes` | rol admin | UC-04 |
| Historial de precios | `GET /api/products/{id}/price-changes` | rol admin | (auditoría UC-04) |
| Descatalogar | `POST /api/products/{id}/discontinue` | rol admin | UC-05 |
| Listado CMS | `GET /api/products?status=&categoryId=&text=&page=` | rol admin | UC-06 |
| Listado web | `GET /api/products/published?categoryId=&page=` | **pública** | UC-07 |
| Ficha web | `GET /api/products/published/{idOrSku}` | **pública** | UC-07 |

- Las rutas públicas son un subárbol propio (`/published`) en vez de "el mismo GET con
  filtro por rol": la fuga de borradores queda imposible por diseño (port in público solo
  ve PUBLICADO) y la configuración de seguridad es un `permitAll` sobre un prefijo, no
  lógica condicional.
- `publish`/`discontinue`/`price-changes` como sub-recursos de acción: son comandos de
  negocio con reglas propias, no un `PATCH` genérico de estado (un `PATCH status=PUBLICADO`
  esconde la validación de completitud y empobrece los errores).
- Errores de negocio: `ProductNotPublishableException` → 422 con la lista de carencias;
  `DuplicateSkuException` → 409; transición inválida → 409; not found → 404. El mapeo
  exhaustivo lo permite la jerarquía sealed de excepciones (switch sin default).

## 6. Réplicas de masterdata

Según el análisis (sección 6), sin cambios: tablas `md_categoria`, `md_marca`,
`md_tipo_iva` en `productdb`, **sembradas por changeset de Liquibase (contexto `local`)**
mientras los eventos de catalog-ms no existan (A-3). El consumidor Kafka
(`CategoryChanged`/`TaxRateChanged`, idempotente vía `processed_events`, con DLQ) se deja
**diseñado pero sin implementar** en fase 1: no hay productor al otro lado; implementarlo
ahora sería código sin forma de probarse de verdad.

Validación en dos niveles (I-6): blanda en borrador (aviso en la respuesta del CMS),
estricta al publicar (carencia bloqueante). Implementada como se describe en 3.1.

## 7. Puntos de integración con el monorepo (checklist para el dev)

| Punto | Valor | Dónde |
|---|---|---|
| Puerto | **8085** | `application.yml` (común, sin URLs) |
| Persistencia | **Spring Data JDBC** (decisión PO 2026-07-06 para los micros nuevos): persistencia orientada al agregado, sin proxies ni lazy-loading; entidades planas + `CrudRepository`, `@Version` para optimistic locking | `infrastructure` |
| BD | `productdb` | añadir a `docker/postgres/init/01-create-databases.sql` |
| Gateway | ruta `/api/products/**` → `:8085` | `arqui-gateway` (recordar `permitAll` NO se hace en gateway: el edge valida JWT solo donde toca; las rutas públicas se declaran públicas en gateway Y en el micro) |
| Arranque | entrada con `JAVA_HOME=$JAVA25` + build en la fase de install | `start-all.sh` (patrón de notification-ms, línea 135) |
| Seguridad | resource server JWT contra JWKS de user-ms (:8081) — defensa en profundidad, driver | `bootstrap` (config) |
| Kafka | topic `arqui.product.events`, key = productId | compose ya tiene Kafka :9092 (fase 0) |
| Perfiles | `application.yml` / `-local` / `-cloud` según conventions.md | `bootstrap` |
| Logging | `logback-spring.xml` idéntico al común + baggage | `bootstrap` |
| Virtual threads | `spring.threads.virtual.enabled: true` | `application.yml` |
| Liquibase | changelogs en `infrastructure-persistence-jdbc`; activación y réplicas masterdata sembradas con contexto | `bootstrap` |

## 8. Plan de tests (lo que qa exigirá)

| Nivel | Qué | Herramienta |
|---|---|---|
| Dominio | invariantes I-1..I-7 con JUnit puro, **sin Spring ni mocks**: transiciones exhaustivas, historial sin huecos/solapes, completitud al publicar, físico vs digital | JUnit 5 en `domain` |
| Arquitectura | dominio sin framework, application sin infrastructure, naming de ports/adapters (UseCase/Repository/Jdbc*, prohibidos Dao/Impl en ports) | ArchUnit en `bootstrap` (ve todos los módulos) |
| Integración | outbox: mismo commit agrega fila; relay publica y marca; `JdbcProductRepository` con optimistic locking | Testcontainers (Postgres + Kafka) en `infrastructure` |
| Contrato | cada evento emitido valida contra su JSON Schema de `contracts/` | test de productor en `infrastructure`; Pact al llegar order-ms |
| API | controller implementa la interfaz generada; 401/403 por superficie; 422 con carencias | slice tests en `infrastructure`/`bootstrap` |

---

*Pendientes que deja este diseño:* actualizar la mención `ProductCreated` →
`ProductPublished` en `docs/architecture.md`; decisión de negocio sobre categorías
desactivadas con productos publicados (del PO, ya anotada por el analista).

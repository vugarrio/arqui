# Convenciones para microservicios hexagonales multimódulo

> Contexto normativo para personas y asistentes de IA que creen o modifiquen microservicios de
> este monorepo. Si un cambio entra en conflicto con estas reglas, se mantiene la regla o se
> registra una excepción justificada mediante ADR y se anota en
> [technical-debt.md](technical-debt.md).

**Relación con el resto de la documentación.** Este documento cubre *cómo se aplica la
arquitectura hexagonal dentro de un micro*: capas, puertos, adaptadores, naming y traducción de
errores. Lo transversal que no es hexagonal —stacks por micro, perfiles, logging, plataforma
compartida, Liquibase, Kafka— vive en [conventions.md](conventions.md),
[messaging-patterns.md](messaging-patterns.md), [liquibase.md](liquibase.md) y
[observability.md](observability.md); aquí se enlaza, no se copia.

## 0. Alcance: a qué micros aplica hoy

Esta convención es la **referencia obligatoria para micros nuevos** y para todo código nuevo en
los micros que ya la cumplen. No todos los micros del monorepo la cumplen, y es importante
saberlo antes de tomar uno como ejemplo:

| Micro | Estado | Desviación |
|---|---|---|
| `arqui-product-ms` | ✅ Referencia | — |
| `arqui-order-ms` | ✅ Referencia | — |
| `arqui-billing-ms` | ✅ Referencia | — |
| `arqui-user-ms` | ⚠️ Parcial | Boot 3.5 + JPA; declara beans sin proxy transaccional; raíz `es.ugarrio.arqui.user`; naming de puertos/adapters con sufijo `Port`/`Adapter` (escuela *Get Your Hands Dirty*, deliberado — ver más abajo). Con `ArchitectureTest` desde D-7 (cerrada 2026-08-12): 7 reglas, sin las 3 de naming de tecnología a propósito |
| `arqui-notification-ms` | ✅ Referencia | Paquetes planos (`output`/`usecase`/`channels`/`messaging`/`persistence`/`rest`, sin segmento `application`/`infrastructure`/`bootstrap` literal) — funcionalmente equivalente, el `ArchitectureTest` de D-7 (cerrada 2026-08-12) está adaptado a esa forma |
| `arqui-catalog-ms` | ❌ No la sigue | Puertos y `*UseCase` en `domain`; mediator (`SpringMediator`, `PipelineBehavior`) en `application`; `@Transactional` en los adaptadores; sin traducción de errores gRPC ([D-6](technical-debt.md#d-6--catalog-ms-fuera-de-la-plataforma-común)) |

**catalog-ms es un micro externo.** No es de los 5 propios, no lo mantenemos nosotros y **de
momento no se adapta al estándar de arqui** (decisión 2026-08-11): no se toca ni para el BOM, ni
para el security-starter, ni para observabilidad — el coste que eso deja abierto está escrito en
[D-6](technical-debt.md#d-6--catalog-ms-fuera-de-la-plataforma-común). Es la razón por la que
aparece como ❌ y no como deuda a ejecutar.

**No copies de catalog-ms.** Es el micro más antiguo y el único con gRPC, lo que lo convierte en
una trampa: su estructura de módulos es correcta, su reparto de responsabilidades no.

**Las desviaciones de naming no se persiguen con un renombrado masivo.** Cambiar el nombre de una
clase no cambia el comportamiento, así que no entra en
[technical-debt.md](technical-debt.md) —su criterio es "coste real o bajo carga"— y un refactor de
ese tipo es puro ruido en el diff. El criterio es:

- **user-ms**: tres clases (`UserPersistenceAdapter`, `RolePersistenceAdapter`,
  `BcryptPasswordEncoderAdapter`) y un puerto (`PasswordEncoderPort`). Se renombran **la próxima
  vez que alguien toque ese micro**, no antes y no como tarea propia.
- **notification-ms** ya no es ejemplo de esto: sus 8 puertos y 9 adaptadores se renombraron
  completos, en la misma pasada que quitó `@Service` de `application` (D-1, cerrada
  2026-08-12) — renombrar solo los adaptadores habría dejado `SmtpEmailSender implements
  EmailSenderOutPort`, medio migrado y peor que consistente, así que no se hizo a medias.

## 1. Objetivo y principios

Cada microservicio representa un único **bounded context**, es propietario de sus datos y expone
contratos estables. La arquitectura sigue el modelo hexagonal:

```mermaid
flowchart LR
    BOOT["&lt;micro&gt;-bootstrap"] -->|"depende de"| INFRA["&lt;micro&gt;-infrastructure-*"]
    INFRA -->|"depende de"| APP["&lt;micro&gt;-application"]
    APP -->|"depende de"| DOM["&lt;micro&gt;-domain"]
```

- **Domain** contiene lenguaje de negocio, agregados, Value Objects, eventos e invariantes.
- **Application** define los casos de uso y los puertos necesarios para ejecutarlos.
- **Infrastructure** contiene adaptadores de entrada y salida para tecnologías concretas.
- **Bootstrap** es el único ejecutable y el único *composition root*: configura beans, perfiles,
  seguridad, transacciones y migraciones.

**El compilador es la policía**: las dependencias entre módulos van en una sola dirección, y esa
dirección la impone el POM. Una violación no es un aviso en una revisión de código, es un error de
compilación. ArchUnit (§11) cubre lo que el compilador no ve: nombres, paquetes y anotaciones.

**Límite obligatorio de Spring**

```text
domain y application: sin Spring
infrastructure y bootstrap: Spring permitido
```

`domain` y `application` no importan APIs de Spring ni usan sus anotaciones. Los adaptadores de
infraestructura pueden usar Spring para integrar tecnologías, y `bootstrap` puede usarlo para componer
la aplicación, aplicar transacciones, configurar seguridad y habilitar observabilidad.

La tecnología nunca condiciona el modelo de negocio. Un cambio de JPA a JDBC, MongoDB, REST, gRPC
o Kafka debe afectar al adaptador y a su configuración, no al dominio ni a los casos de uso.

## 2. Matiz DDD importante: entidades, agregados y Value Objects

Un `Value Object` es inmutable, no tiene identidad propia y se compara por el valor de todos sus
atributos.

Para un microservicio de usuarios:

- `Address` es normalmente un Value Object: calle, número, ciudad, código postal y país describen
  un valor sin ciclo de vida independiente.
- `Department` **solo** es Value Object si es un dato inmutable, sin identidad ni administración
  propia, por ejemplo `Department(code, name)`.
- Si un departamento tiene responsables, jerarquía, empleados, estado, permisos o es administrado
  por otro contexto, **no** es un Value Object de `User`. Debe representarse como `DepartmentId` o
  `DepartmentRef` y, si hace falta validación local, mantenerse como una proyección recibida por
  eventos.
- `User` es el Aggregate Root. Sus métodos son la única forma de cambiar su estado y deben
  proteger sus invariantes.

No se usan entidades JPA, DTO REST, mensajes Kafka ni anotaciones Spring dentro del dominio.

## 3. Estructura de referencia completa

El siguiente ejemplo es la estructura canónica de un micro ficticio, `users-ms`. Es **ficticio a
propósito**: no confundir con `arqui-user-ms`, que es legacy y no sigue esta convención (ver §0).
En este monorepo los módulos reales se llaman `arqui-<contexto>-ms-<capa>`.

El ejemplo incluye REST, gRPC, cliente REST saliente, Kafka entrante y saliente, y las tres
alternativas de persistencia. Sobre esto último, lee antes §3.2: **un micro implementa una sola**.

```text
users-ms/
├── pom.xml
├── README.md
├── AGENTS.md
├── docs/
│   ├── adr/
│   │   └── 0001-persistencia-principal.md
│   ├── analysis.md
│   └── design.md
├── contracts/                                  ← JSON Schema de los eventos que PUBLICA
│   ├── user-registered.v1.schema.json
│   └── user-address-changed.v1.schema.json
│
├── users-ms-domain/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/arqui/users/domain/
│       │   ├── common/
│       │   │   ├── AggregateRoot.java
│       │   │   ├── DomainEvent.java
│       │   │   └── DomainException.java
│       │   └── user/
│       │       ├── User.java
│       │       ├── UserId.java
│       │       ├── Email.java
│       │       ├── PersonName.java
│       │       ├── Address.java
│       │       ├── DepartmentRef.java
│       │       ├── UserStatus.java
│       │       ├── policy/
│       │       │   └── UserRegistrationPolicy.java
│       │       ├── event/
│       │       │   ├── UserRegistered.java
│       │       │   ├── UserAddressChanged.java
│       │       │   └── UserDepartmentChanged.java
│       │       └── exception/
│       │           ├── DuplicateEmailException.java
│       │           └── InvalidUserStateException.java
│       └── test/java/com/arqui/users/domain/user/
│           ├── UserTest.java
│           └── AddressTest.java
│
├── users-ms-application/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/arqui/users/application/
│       │   ├── port/
│       │   │   ├── in/
│       │   │   │   └── user/
│       │   │   │       ├── RegisterUserUseCase.java
│       │   │   │       ├── GetUserUseCase.java
│       │   │   │       ├── SearchUsersUseCase.java
│       │   │   │       ├── ChangeUserAddressUseCase.java
│       │   │   │       ├── ChangeUserDepartmentUseCase.java
│       │   │   │       └── SyncDepartmentUseCase.java
│       │   │   └── out/
│       │   │       ├── department/
│       │   │       │   └── DepartmentCatalog.java
│       │   │       ├── messaging/
│       │   │       │   └── UserEventPublisher.java
│       │   │       └── persistence/
│       │   │           ├── UserRepository.java
│       │   │           └── ProcessedEventRepository.java
│       │   ├── user/
│       │   │   ├── command/
│       │   │   │   ├── RegisterUserCommand.java
│       │   │   │   ├── ChangeUserAddressCommand.java
│       │   │   │   ├── ChangeUserDepartmentCommand.java
│       │   │   │   └── SyncDepartmentCommand.java
│       │   │   ├── result/
│       │   │   │   ├── UserView.java
│       │   │   │   └── UserPage.java
│       │   │   └── usecase/
│       │   │       ├── RegisterUserUseCaseImpl.java
│       │   │       ├── GetUserUseCaseImpl.java
│       │   │       ├── SearchUsersUseCaseImpl.java
│       │   │       ├── ChangeUserAddressUseCaseImpl.java
│       │   │       ├── ChangeUserDepartmentUseCaseImpl.java
│       │   │       └── SyncDepartmentUseCaseImpl.java
│       │   └── common/
│       │       └── PageResult.java
│       └── test/java/com/arqui/users/application/
│           ├── user/usecase/RegisterUserUseCaseImplTest.java
│           └── support/InMemoryUserRepository.java
│
├── users-ms-infrastructure/                    ← POM agregador, sin código
│   ├── pom.xml
│   │
│   ├── users-ms-infrastructure-rest/
│   │   ├── pom.xml
│   │   └── src/
│   │       ├── main/
│   │       │   ├── java/com/arqui/users/infrastructure/rest/
│   │       │   │   ├── controller/UserController.java
│   │       │   │   ├── mapper/UserRestMapper.java
│   │       │   │   └── exception/RestExceptionHandler.java
│   │       │   └── resources/openapi/users-api.yaml  ← contrato REST: fuente única
│   │       └── test/java/com/arqui/users/infrastructure/rest/
│   │           └── UserControllerTest.java
│   │           # api/ y model/ los genera el plugin OpenAPI en target/generated-sources
│   │
│   ├── users-ms-infrastructure-client-rest/
│   │   ├── pom.xml
│   │   └── src/
│   │       ├── main/java/com/arqui/users/infrastructure/department/
│   │       │   ├── RestDepartmentCatalog.java
│   │       │   ├── DepartmentClientMapper.java
│   │       │   └── DepartmentClientConfig.java
│   │       └── test/java/com/arqui/users/infrastructure/department/
│   │           └── RestDepartmentCatalogTest.java
│   │
│   ├── users-ms-infrastructure-messaging/
│   │   ├── pom.xml
│   │   └── src/
│   │       ├── main/java/com/arqui/users/infrastructure/messaging/
│   │       │   ├── consumer/
│   │       │   │   ├── DepartmentEventsConsumer.java
│   │       │   │   ├── DepartmentChangedEnvelope.java
│   │       │   │   └── KafkaConsumerConfig.java
│   │       │   └── outbox/
│   │       │       ├── OutboxUserEventPublisher.java
│   │       │       ├── UserOutboxRelay.java
│   │       │       └── UserEventJsonMapper.java
│   │       └── test/java/com/arqui/users/infrastructure/messaging/
│   │           ├── DepartmentEventsConsumerTest.java
│   │           └── UserOutboxRelayIntegrationTest.java
│   │
│   ├── users-ms-infrastructure-persistence-jdbc/
│   │   ├── pom.xml
│   │   └── src/
│   │       ├── main/
│   │       │   ├── java/com/arqui/users/infrastructure/persistence/
│   │       │   │   ├── user/                      ← un sub-paquete POR DOMINIO
│   │       │   │   │   ├── adapter/JdbcUserRepository.java
│   │       │   │   │   ├── entity/UserEntity.java
│   │       │   │   │   ├── mapper/UserPersistenceMapper.java
│   │       │   │   │   └── repository/SpringDataUserRepository.java
│   │       │   │   └── config/PersistenceConfig.java
│   │       │   └── resources/db/                  ← changelogs: el DDL vive con el adapter (§9.2)
│   │       │       ├── changelog.xml
│   │       │       └── changelogs/
│   │       │           ├── changelog-0001-schema.xml
│   │       │           └── changelog-0002-outbox.xml
│   │       └── test/java/com/arqui/users/infrastructure/persistence/
│   │           └── user/JdbcUserRepositoryIntegrationTest.java
│   │
│   ├── users-ms-infrastructure-persistence-jpa/        ← alternativa, ver §3.2
│   │   └── src/main/java/com/arqui/users/infrastructure/persistence/user/
│   │       ├── adapter/JpaUserRepository.java
│   │       ├── entity/UserEntity.java
│   │       ├── entity/AddressEmbeddable.java
│   │       ├── mapper/UserPersistenceMapper.java
│   │       └── repository/SpringDataUserRepository.java
│   │
│   ├── users-ms-infrastructure-persistence-mongodb/    ← alternativa, ver §3.2
│   │   └── src/main/java/com/arqui/users/infrastructure/persistence/user/
│   │       ├── adapter/MongoUserRepository.java
│   │       ├── document/UserDocument.java
│   │       ├── mapper/UserPersistenceMapper.java
│   │       └── repository/SpringDataMongoUserRepository.java
│   │
│   └── users-ms-infrastructure-persistence-redis/      ← almacén EFÍMERO, ver §3.3
│       └── src/main/java/com/arqui/users/infrastructure/persistence/session/
│           └── adapter/RedisSessionRepository.java
│
└── users-ms-bootstrap/
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/arqui/users/bootstrap/
        │   │   ├── UsersApplication.java
        │   │   └── config/
        │   │       ├── BeanConfiguration.java
        │   │       ├── SecurityConfig.java
        │   │       └── ObservabilityConfig.java
        │   └── resources/
        │       ├── application.yml            ← spring.liquibase.* activa los changelogs de arriba
        │       ├── application-local.yml
        │       ├── application-cloud.yml
        │       └── logback-spring.xml
        └── test/java/com/arqui/users/bootstrap/
            ├── architecture/ArchitectureTest.java
            └── UsersApplicationTest.java
```

Notas sobre esta estructura:

- **`infrastructure` es un POM agregador con un submódulo por adapter o capacidad** (decisión PO
  2026-07-11, los 6 micros). Los paquetes Java **no** cambian por trocear: `JdbcUserRepository`
  vive en `es.ugarrio.arqui.user.infrastructure.persistence.adapter` aunque su módulo Maven se llame
  `…-persistence-jdbc`. Las dependencias entre submódulos son unidireccionales, sin ciclos.
- **Un submódulo por TIPO DE ADAPTER, nunca por dominio.** `-persistence`, `-rest`,
  `-client-rest`, `-messaging`, y los que cada micro necesite por capacidad **técnica**:
  `-security` (user-ms), `-channels` (notification-ms), `-scheduling` (order-ms), `-pdf`
  (billing-ms). Un submódulo `-payment` o `-promotion` —por sub-dominio— **no**: dentro de cada
  adapter va **un sub-paquete por dominio**, y así el mismo dominio se reconoce en los tres
  sitios donde aparece:

  ```text
  persistence/{order,stock,payment,promotion,cart,replica}/{adapter,entity,mapper,repository}
  rest/{controller,mapper,exception,payment}
  client/payment/
  ```

  order-ms tuvo hasta 2026-08-09 submódulos `-cart`, `-payment` y `-promotion`; se disolvieron en
  los adapters. **Si un sub-dominio tiene frontera vigilada por ArchUnit** —como I-18 y I-25 en
  order-ms, que buscan `..payment..` y `..promotion..`— **el sub-paquete debe llamarse igual que
  el paquete de dominio**, o la regla deja de encontrarlo.
- **Las migraciones Liquibase viven en el módulo de persistencia relacional**, no en `bootstrap`: el
  esquema es la definición física de lo que el adaptador mapea, y fuera de él nadie sabe que
  existen tablas. Detalle en §9.2.
- **El código generado no se versiona ni se edita**: las interfaces `api/` y los `model/` de
  OpenAPI salen del plugin de build en `target/generated-sources/`. El codegen vive **siempre en
  `-rest`**, junto al contrato del que sale (§8.1).
- **gRPC no aparece aquí a propósito**: hoy solo lo expone catalog-ms, que no sigue esta
  convención. Su estructura y sus reglas están aisladas en §8.6.

### 3.1 Contratos públicos

`contracts/` contiene las especificaciones públicas que el micro intercambia con otros sistemas.
No contiene clases Java del dominio, DTOs internos ni código de adaptadores. Su finalidad es
documentar, generar código de transporte y validar la compatibilidad entre productores y
consumidores.

Cada tipo de contrato vive donde su herramienta lo necesita, y **solo ahí**:

| Contrato | Dónde vive | Propietario | Uso |
|---|---|---|---|
| REST | `<micro>-infrastructure-rest/src/main/resources/openapi/<micro>-api.yaml` (§8.1) | el propio micro, como proveedor | Fuente única del API: el plugin genera interfaces y DTOs, el controller las implementa |
| Eventos publicados | `contracts/<evento>.v1.schema.json` en la raíz del micro | el propio micro, como productor | Validar el payload antes de publicar y ofrecer el contrato a sus consumidores |
| Eventos consumidos | el `contracts/` del **micro productor** | el productor, nunca el consumidor | El consumidor valida contra el schema del productor; no crea ni modifica una copia propia |
| gRPC | ver §8.6 | — | — |

Por ejemplo, `order-paid.v2.schema.json` vive en `arqui-order-ms/contracts/` porque order-ms es
quien lo publica. notification-ms y billing-ms lo consumen y **no** guardan una copia: el contrato
tiene un solo dueño y un solo fichero. Si algún día un productor queda fuera del monorepo, ahí sí
tendría sentido fijar una copia versionada en el consumidor, marcada explícitamente como
referencia externa de solo lectura.

El sufijo `.v1` identifica la versión del contrato. Añadir un campo opcional suele ser compatible;
eliminar, renombrar o cambiar el tipo de un campo obligatorio requiere publicar una versión nueva,
por ejemplo `order-paid.v2.schema.json` conviviendo con `v1` hasta que no queden consumidores del
anterior. REST, eventos y gRPC se traducen en sus adaptadores hacia puertos y tipos internos;
ninguno expone directamente un agregado de dominio.

### 3.2 Las tres alternativas de persistencia son un convenio de nombres

`-persistence-jpa`, `-persistence-jdbc` y `-persistence-mongodb` aparecen juntos en §3 para fijar
**cómo se llamaría cada uno** el día que un micro necesite esa tecnología. No son una plantilla a
generar entera:

- **Un micro implementa uno, y solo uno.** No se adoptan varias tecnologías de persistencia por
  anticipación (§9).
- La elección se registra en un ADR del micro.
- Los tres implementan el mismo puerto `UserRepository` y comparten el mismo paquete Java
  (`…infrastructure.persistence`), de modo que sustituir uno por otro no toca ni el dominio, ni
  los casos de uso, ni el resto de infraestructura.
- Hoy en el monorepo: JPA en los legacy (user-ms, catalog-ms), **Spring Data JDBC en los nuevos**
  (decisión 2026-07-06), MongoDB en ninguno.

### 3.3 El almacén efímero es otro módulo, no una tecnología alternativa

`-persistence-redis` **no compite** con `-persistence-jdbc`: conviven. La regla de "una sola
tecnología" de §3.2 aplica al **almacén principal del agregado**; un almacén efímero es otra cosa
y por eso va en su propio módulo:

| | `-persistence-jdbc` | `-persistence-redis` |
|---|---|---|
| Qué guarda | Los agregados: verdad duradera | Estado efímero con caducidad |
| Transacciones | Sí, y es la frontera del caso de uso | No las hay |
| Si se pierde el dato | Incidente | Comportamiento previsto (TTL) |

Un módulo por tecnología significa **un conjunto de dependencias por módulo**: quien necesita
Postgres no arrastra el cliente de Redis y viceversa.

Precedente: order-ms guarda el carrito en Redis (`RedisCartRepository` → puerto `CartRepository`,
clave `cart:{cartId}`, TTL deslizante de ~7 días) mientras pedidos, stock, pagos y cupones viven
en Postgres.

Y la regla que no cambia por esto: **el puerto sigue sin nombrar la tecnología**. `CartRepository`,
no `RedisCartRepository`; el día que haya caché será `ProductPriceCache`, no `RedisCache` (§5,
regla 1).

## 4. Responsabilidad de cada capa

| Capa | Incluye | No incluye |
|---|---|---|
| `domain` | Agregados, VOs, reglas, `DomainPolicy` puras, excepciones de negocio y eventos | Puertos, Spring, JPA, MongoDB, JDBC, HTTP, gRPC, Kafka, DTOs, **logger** |
| `application` | Puertos, comandos, resultados, orquestación de casos de uso y **el log INFO de los hitos de negocio** | Anotaciones Spring, `@Transactional`, entidades de persistencia, clientes HTTP, productores Kafka |
| `infrastructure` | Controllers, servicios gRPC, listeners Kafka, repositorios, clientes REST, entidades/documentos y mappers | Reglas de negocio duplicadas |
| `bootstrap` | Arranque, inyección, perfiles, transacciones, seguridad, migraciones y observabilidad | Lógica de negocio, SQL, mapeos o controladores |

Sentido de la ejecución (la dependencia de compilación va justo al revés, ver §1):

```mermaid
flowchart LR
    subgraph IN["infrastructure · adapters de entrada"]
        REST["UserController<br/>REST"]
        GRPC["UserGrpcService<br/>gRPC"]
        KIN["DepartmentEventsConsumer<br/>Kafka"]
    end

    subgraph APP["application"]
        PIN["port/in<br/>RegisterUserUseCase"]
        UC["usecase<br/>RegisterUserUseCaseImpl"]
        POUT["port/out<br/>UserRepository<br/>UserEventPublisher<br/>DepartmentCatalog"]
    end

    subgraph DOM["domain"]
        AGG["User · Aggregate Root<br/>Email · Address<br/>UserRegistered"]
    end

    subgraph OUT["infrastructure · adapters de salida"]
        DB["JdbcUserRepository"]
        MQ["OutboxUserEventPublisher"]
        HTTP["RestDepartmentCatalog"]
    end

    REST --> PIN
    GRPC --> PIN
    KIN --> PIN
    PIN --> UC
    UC --> AGG
    UC --> POUT
    POUT --> DB
    POUT --> MQ
    POUT --> HTTP
```

Lo importante del diagrama: **los casos de uso y los puertos están en `application`, no en
`domain`**. El dominio es el centro y no sabe que existe un caso de uso, un repositorio ni un
publicador de eventos.

### 4.1 Por qué los puertos viven en `application`

En esta convención todos los puertos de entrada y salida se definen en `application`, nunca en
`domain`. Algunos proyectos consideran que dominio y aplicación forman un único núcleo y ubican
interfaces como `UserRepositoryPort` o `RegisterUserUseCase` en dominio —es exactamente lo que
hace catalog-ms. Esta convención no adopta ese enfoque.

Se elige `application` por separación clara de responsabilidades:

| Motivo | Consecuencia práctica |
|---|---|
| Un caso de uso es un contrato de la aplicación, no una regla del agregado | `RegisterUserUseCase` expresa una capacidad ofrecida a REST, gRPC o Kafka; `User` no necesita saber que esa operación existe. |
| Los puertos de salida son necesidades de orquestación | `UserRepository`, `UserEventPublisher` y `DepartmentCatalog` los necesita el caso de uso para cargar, guardar o integrar datos; el agregado recibe valores ya resueltos. |
| El dominio se mantiene autocontenido y reusable | Se puede instanciar y probar `User` sin repositorios, clientes, mocks ni conocimiento de operaciones externas. |
| Se evitan conceptos de aplicación en el lenguaje del dominio | Comandos, resultados, paginación, permisos y flujos de trabajo no contaminan paquetes de agregados, VOs y eventos. |
| La dirección Maven es inequívoca | `application` depende de `domain`; `domain` no depende de ninguna capa. La estructura impide que un puerto acabe con DTOs o detalles de orquestación. |
| Se simplifica la evolución técnica | Cambiar JPA, JDBC, MongoDB, cliente REST o Kafka cambia un adaptador que implementa un contrato de aplicación, sin tocar el dominio. |

Por ejemplo, antes de asignar un departamento, `ChangeUserDepartmentUseCase` puede consultar
`DepartmentCatalog`. Tras validar el resultado, llama a `user.changeDepartment(departmentRef)`. El
agregado recibe un `DepartmentRef` de dominio, no un cliente REST ni un repositorio. De esta forma
la invariante permanece dentro de `User` y la comunicación remota permanece fuera.

Una `DomainPolicy` no es un puerto. Es una regla determinista del dominio, implementada con tipos
de dominio y sin I/O, adaptadores ni dependencias externas. Por ejemplo,
`UserRegistrationPolicy` puede decidir si una combinación de `Email`, `DepartmentRef` y
`UserStatus` es válida:

```java
public final class UserRegistrationPolicy {
    public boolean isAllowed(Email email, DepartmentRef department, UserStatus initialStatus) {
        return !initialStatus.isDisabled() && (email.isCorporate() || department.allowsExternalUsers());
    }
}
```

La política no consulta una base de datos, no llama a un servicio remoto y no tiene una
implementación de infraestructura.

Si una regla necesita datos externos, aplicación obtiene esos datos mediante un puerto y pasa al
agregado un Value Object, una proyección o un argumento ya resuelto. Por tanto,
`RegisterUserUseCase`, `UserRepository`, `UserEventPublisher` y `DepartmentCatalog` siempre
permanecen en `application`; no existe una excepción mediante ADR para ubicarlos en `domain`.

El estilo viene de `arqui-user-ms` y se adoptó como convención de los micros nuevos (decisión PO
2026-07-06) — ver [dev-backend-boot4.md](../.claude/agents/dev-backend-boot4.md) y
[design.md de product-ms](../arqui-product-ms/docs/design.md).

### 4.2 Puertos de entrada

Cada puerto de entrada modela una intención de negocio y debe ser pequeño, explícito y testeable:

```java
public interface ChangeUserAddressUseCase {
    UserView execute(ChangeUserAddressCommand command);
}
```

Los adaptadores REST, gRPC y Kafka invocan puertos de entrada. Nunca invocan `*UseCaseImpl` ni
repositorios. **No se introduce un mediador ni un bus de comandos/queries** entre el adaptador y
el puerto: es la abstracción que catalog-ms añadió y que no ha pagado su coste.

### 4.3 Puertos de salida

Los puertos de salida describen una capacidad que la aplicación necesita, sin nombrar una
tecnología:

```java
public interface UserRepository {
    Optional<User> findById(UserId id);
    Optional<User> findByEmail(Email email);
    User save(User user);
}

public interface DepartmentCatalog {
    Optional<DepartmentRef> findById(String departmentId);
}
```

JPA, JDBC, MongoDB y REST son implementaciones de estos puertos, no parte de su nombre ni de su
contrato.

## 5. Convenciones de nombres

Tienes **tres espacios** para poner información —el paquete, el nombre de la interfaz y el nombre
de la clase— y la regla que gobierna todo lo demás es **no repetir información entre ellos**:

```text
infrastructure/persistence/user/adapter/  JdbcUserRepository  implements  UserRepository
└────── dónde vive, de qué dominio y qué papel ─┘ └ con qué ┘            └ qué capacidad ┘
```

**Regla 1 — el puerto se nombra por la capacidad, en lenguaje de negocio.** `UserRepository`,
`BankPaymentGateway`, `InvoicePdfRenderer`, `InvoiceNumberSequence`. Sin sufijo `Port` (el paquete
`port/out` ya lo dice, y lo dice una vez en lugar de en cada clase) y **sin tecnología dentro**.
Esta es la regla que de verdad protege la arquitectura: el día que un puerto se llama
`RestBankClient` en vez de `BankPaymentGateway`, sustituir el adaptador obliga a renombrar la
aplicación entera, y ahí se ha perdido lo que la hexagonal daba.

**Regla 2 — el adaptador de salida se nombra `<Tecnología><NombreDelPuerto>`.** `JdbcUserRepository`,
`RedisCartRepository`, `StripePaymentGateway`. El puerto ya aporta el rol (`Repository`, `Gateway`,
`Renderer`) y el paquete ya dice `adapter`: un sufijo `Adapter` lo nombraría por tercera vez. La
única pregunta que el nombre del puerto no puede responder es *"¿con qué está implementado?"*, y
ese es justo el hueco que debe llenar el nombre de la clase.

> **Coste asumido de la regla 2**: la clase y su interfaz se parecen mucho. Leyendo
> `UserRepository repo = …` en un test hay que mirar el import para saber si es el puerto o el
> adaptador. Con sufijo `Adapter` se vería de un vistazo. Se acepta a cambio de que el nombre
> transporte la tecnología, que es la información escasa.
>
> **Única excepción**: si el puerto no lleva un sustantivo de rol y el prefijo de tecnología solo
> no desambigua, entonces sí `Adapter`. Es raro, y casi siempre significa que el puerto está mal
> nombrado.

| Elemento | Convención | Ejemplo | Ubicación |
|---|---|---|---|
| Aggregate Root | Sustantivo de negocio | `User` | `domain/user/` |
| Identificador | `<Concepto>Id` | `UserId` | `domain/user/` |
| Value Object | Sustantivo de negocio | `Address`, `Email`, `DepartmentRef` | `domain/user/` |
| Política de dominio | `<Concepto>Policy` | `UserRegistrationPolicy` | `domain/user/policy/` |
| Evento de dominio | Pasado de negocio | `UserRegistered` | `domain/user/event/` |
| Puerto de entrada | `<Verbo><Concepto>UseCase` | `RegisterUserUseCase` | `application/port/in/<contexto>/` |
| Puerto de salida de persistencia | `<Concepto>Repository` | `UserRepository` | `application/port/out/persistence/` |
| Puerto de salida externo | Capacidad de negocio | `DepartmentCatalog`, `BankPaymentGateway` | `application/port/out/<capacidad>/` |
| Puerto de eventos | `<Concepto>EventPublisher` | `UserEventPublisher` | `application/port/out/messaging/` |
| Comando | `<Verbo><Concepto>Command` | `RegisterUserCommand` | `application/<contexto>/command/` |
| Resultado de aplicación | `<Concepto>View`, `Result` o `Page` | `UserView`, `UserPage` | `application/<contexto>/result/` |
| Implementación de caso de uso | `<UseCase>Impl` | `RegisterUserUseCaseImpl` | `application/<contexto>/usecase/` |
| Adaptador JDBC | `Jdbc<Concepto>Repository` | `JdbcUserRepository` | `infrastructure/persistence/<dominio>/adapter/` |
| Adaptador JPA | `Jpa<Concepto>Repository` | `JpaUserRepository` | `infrastructure/persistence/<dominio>/adapter/` |
| Adaptador MongoDB | `Mongo<Concepto>Repository` | `MongoUserRepository` | `infrastructure/persistence/<dominio>/adapter/` |
| Repositorio interno Spring Data | `SpringData<Concepto>Repository` | `SpringDataUserRepository` | `infrastructure/persistence/<dominio>/repository/` |
| Entidad de persistencia | `<Concepto>Entity` | `UserEntity` | `infrastructure/persistence/<dominio>/entity/` |
| Documento MongoDB | `<Concepto>Document` | `UserDocument` | `infrastructure/persistence/<dominio>/document/` |
| Mapper de persistencia | `<Concepto>PersistenceMapper` | `UserPersistenceMapper` | `infrastructure/persistence/<dominio>/mapper/` |
| Adaptador REST entrante | `<Concepto>Controller` | `UserController` | `infrastructure/rest/controller/` |
| Adaptador gRPC entrante | `<Concepto>GrpcService` | `UserGrpcService` | `infrastructure/grpc/service/` |
| Interceptor de errores gRPC | `GrpcExceptionInterceptor` | `GrpcExceptionInterceptor` | `infrastructure/grpc/error/` |
| Cliente REST saliente | `Rest<Capacidad>` | `RestDepartmentCatalog` | `infrastructure/<capacidad>/` |
| Consumidor Kafka | `<Origen>EventsConsumer` | `DepartmentEventsConsumer` | `infrastructure/messaging/consumer/` |
| Publicador Outbox | `Outbox<Concepto>EventPublisher` | `OutboxUserEventPublisher` | `infrastructure/messaging/outbox/` |
| Relay Kafka | `<Concepto>OutboxRelay` | `UserOutboxRelay` | `infrastructure/messaging/outbox/` |
| Mapper de transporte | `<Concepto><Tecnología>Mapper` | `UserRestMapper`, `UserGrpcMapper` | Junto al adaptador |
| Módulo común de entrada | `<micro>-infrastructure-api-common` | — | Solo con 2+ adapters de entrada |

Quedan prohibidos `IUserService`, `UserServiceImpl`, `UserDao`, `UserAdapter` sin tecnología ni
capacidad, los sufijos `Manager`, `Helper` o `Util` como sustitutos de un nombre de dominio, y los
sufijos `Port` / `OutPort` en los puertos (regla 1).

> **Divergencias conocidas, y por qué no son descuido.** user-ms (`UserPersistenceAdapter`) y
> notification-ms (`EmailOutAdapter` sobre `EmailSenderOutPort`) siguen la convención del libro
> *Get Your Hands Dirty on Clean Architecture* —adaptador nombrado por la capa, puerto con sufijo
> `Port`—, que es de donde sale la propia estructura `port/in`+`port/out` de este monorepo. Es una
> escuela legítima; simplemente no es la elegida aquí. No se renombran: ver §0.
>
> El caso que decidió la elección es `WebNotificationOutPort` de notification-ms, que tiene **dos**
> implementaciones: `RedisPublishingWebAdapter` y `WebSseNotificationOutAdapter`. Para
> distinguirlas hubo que meter la tecnología en el nombre de una de ellas, rompiendo la propia
> convención. Nombrar solo por rol no escala en cuanto un puerto tiene más de un adaptador.
>
> El único descuido real —no una escuela— era `MockBankAdapter` en order-ms, que implementaba
> `BankPaymentGateway`. Renombrado a `MockBankPaymentGateway` el 2026-08-09.

### 5.1 El módulo `-api-common`

En cuanto un micro expone **dos o más adaptadores de entrada** (REST + gRPC, o REST + una API
admin separada), aparece código que ambos necesitan: traducción de paginación, catálogo de
errores, configuración compartida. Ese código va en `<micro>-infrastructure-api-common`.

Reglas:

- No contiene lógica de negocio ni depende de un transporte concreto.
- No depende de ningún otro submódulo de infraestructura (evita ciclos).
- Si solo hay un adaptador de entrada, **no se crea**: es ceremonia sin beneficio.

Precedente en el monorepo: `catalog-infrastructure-api-common`, con la paginación y el mapeo de
errores compartidos entre sus adaptadores REST y gRPC. Es el único; ningún otro micro tiene hoy
dos adaptadores de entrada.

### 5.2 Nombres de módulo Maven

La regla de "no nombrar la tecnología en el puerto" es de **puertos**, no de módulos. Un módulo
Maven sí nombra su tecnología —es la información escasa: qué dependencias arrastra— y el
ejecutable no es la excepción, es el caso más claro: es 100% Spring Boot.

| Módulo | Contenido |
|---|---|
| `<micro>-domain` | Modelo puro |
| `<micro>-application` | Puertos y casos de uso |
| `<micro>-infrastructure-<tecnología>` | Un submódulo por adapter (§3) |
| `<micro>-bootstrap` | Composition root: único ejecutable |

**Por qué `bootstrap` y no `boot` ni `app`/`application` (decisión 2026-08-10):** neutral respecto
al framework —si el día de mañana se migra de Spring Boot a otra cosa, el nombre del módulo no
miente—, y sin las dos colisiones que descartan las otras opciones en este repo: `-application` ya
es la capa hexagonal (puertos y casos de uso), y `-starter` ya significa "módulo de
autoconfiguración reutilizable" (`arqui-security-starter`). Reutilizar cualquiera de las dos
palabras para el ejecutable haría el doc incoherente consigo mismo.

**No hay estándar de industria para este nombre** —`bootstrap`, `boot`, `app`, `launcher`
conviven sin que ninguno domine—; lo que sí es transversal y no se negocia es que el módulo
ejecutable es **hoja del grafo de dependencias**: ningún otro módulo depende de él (§6.1).

catalog-ms usa `catalog-bootstrap` (sin el prefijo `arqui-` de los demás módulos del micro): es
el micro que no sigue esta convención (§0) y no se toca solo por naming (regla del propio §0: un
rename sin cambio de comportamiento es ruido en el diff, no deuda).

## 6. Reglas de dependencias

### 6.1 Dependencias Maven permitidas

| Módulo | Puede depender de | No puede depender de |
|---|---|---|
| `<micro>-domain` | **Solo el JDK** | Cualquier librería externa, `application`, `infrastructure`, `bootstrap`, Spring, JPA, MongoDB, Kafka, gRPC, slf4j, **Lombok** |
| `<micro>-application` | `<micro>-domain`, la API de slf4j y Lombok `@Slf4j` (para el log de hitos de negocio) | `infrastructure`, `bootstrap`, Spring, JPA, MongoDB, Kafka, HTTP, gRPC, cualquier anotación de Lombok que no sea `@Slf4j` |
| `<micro>-infrastructure-*` | `domain`, `application` y sus tecnologías (incluido Lombok `@Slf4j`) | `<micro>-bootstrap` |
| `<micro>-bootstrap` | Todos los módulos internos necesarios y Spring Boot | Ningún módulo debe depender de él |

Sobre `domain` sin librerías: los 5 micros propios tienen `com.github.f4b6a3:uuid-creator` en el
`pom.xml` de su dominio, porque generan identidad con UUIDv7 (§9.1) — `catalog-ms` es la
excepción, su `domain` no declara ninguna dependencia porque su masterdata usa clave natural. Un
micro nuevo que genere identidad lleva uuid-creator y su regla ArchUnit admite `com.github.f4b6a3..`
junto a `java..`; esa es la **única** excepción, y no habilita ninguna otra librería.

Lombok **nunca** entra en `domain` (decisión 2026-08-10, cierra el punto 10 de la revisión), y la
garantía es estructural, no solo de ArchUnit: Lombok se declara en `dependencyManagement` de cada
pom raíz, **no** en las dependencias comunes que hereda todo módulo. Un `domain` que no la declara
explícitamente no la tiene en su classpath — `import lombok.Data` ni siquiera compila, con
independencia de si el micro tiene o no `domainIsPureJava`. Antes de este cambio, el pom raíz de
los 5 micros la declaraba como dependencia común, y solo `domainIsPureJava` (product-ms, order-ms,
billing-ms) evitaba que se usara; en `user-ms` y `notification-ms` (sin esa regla entonces — D-7,
cerrada 2026-08-12) nada lo impedía. El pom de `notification-ms-domain` llegó a "reexcluir" Lombok con un
`<scope>provided</scope>` que en realidad no excluía nada — redeclarar una dependencia no la
quita del classpath; el bloque se retiró junto con este cambio, ya no hace falta.

**Sobre el logging en `application` e `infrastructure` (decisión 2026-08-10, unifica los 5 micros
propios):** el mecanismo es Lombok `@Slf4j`, no `Logger`/`LoggerFactory` a mano. Genera
exactamente el mismo campo (`private static final Logger log =
LoggerFactory.getLogger(Clase.class)`, con `@lombok.Generated`) que el código manual escribía
antes — el criterio de *qué* y *cuándo* loguear no cambia
([conventions.md, qué se loguea](conventions.md#qué-se-loguea-y-a-qué-nivel)). Hasta esta
decisión, `product-ms`, `order-ms` y `billing-ms` bloqueaban `@Slf4j` en `application` porque su
`ArchitectureTest` solo permitía `org.slf4j` y `lombok.Generated` no estaba en la lista; las tres
reglas se actualizaron para admitir también `lombok`/`lombok..` — billing-ms, que no tenía Lombok
en ningún `pom.xml`, lo incorpora igual que product-ms y order-ms (dependencia `optional=true` +
`annotationProcessorPaths`, heredada desde el pom raíz). `user-ms` y `notification-ms` ya usaban
`@Slf4j` desde antes y no cambian.

### 6.2 Reglas de código

1. El dominio no importa ningún paquete de framework y **no tiene logger**.
2. El dominio no define puertos: no contiene interfaces `*UseCase`, `*Repository`, `*Publisher`,
   `*Catalog` ni `*Port`.
3. Una `DomainPolicy` usa exclusivamente tipos de dominio, es determinista y no realiza I/O; no es
   un puerto ni tiene adaptador.
4. La aplicación no lleva `@Service`, `@Component`, `@Transactional` ni usa `ApplicationContext`.
5. No hay mediador ni bus de comandos/queries entre el adaptador y el puerto de entrada.
6. Los adaptadores entrantes dependen de interfaces `*UseCase`, nunca de `*UseCaseImpl`.
7. Los adaptadores de persistencia implementan puertos `*Repository`; las interfaces Spring Data
   son detalles internos que no salen del módulo.
8. **Ningún puerto de salida menciona una tecnología en su nombre ni lleva sufijo `Port`.** Un
   puerto llamado `RestBankClient`, `KafkaPublisher` o `JpaUserPort` es un error de diseño, no de
   estilo: convierte al adaptador en insustituible.
9. Las entidades, filas y documentos nunca salen de infraestructura.
10. REST, gRPC y Kafka tienen DTOs o mensajes propios; no publican agregados del dominio como
    contrato externo.
11. No hay llamadas directas a la base de datos de otro microservicio.
12. Un micro activa **una** alternativa de persistencia (§3.2).
13. Los mappers entre tipos de dominio y tipos de transporte o persistencia viven exclusivamente
    en infraestructura.
14. Las excepciones de dominio y aplicación son agnósticas del transporte; cada adaptador las
    traduce a su semántica externa.
15. Las reglas se validan con ArchUnit en `<micro>-bootstrap`
    (`bootstrap/src/test/java/**/architecture/ArchitectureTest.java`).

## 7. Eventos Kafka

Criterio completo —por qué Outbox y no `KafkaTemplate` directo, por qué `JsonMapper` manual y no
deserializer automático— en [messaging-patterns.md](messaging-patterns.md). Aquí solo lo que
afecta a la estructura hexagonal.

### 7.1 Publicación saliente: Transactional Outbox

El flujo obligatorio para cambios que generen eventos es:

```text
REST o gRPC
  -> ChangeUserAddressUseCase              (frontera transaccional, puesta desde bootstrap)
  -> User.changeAddress(...)               (el agregado registra UserAddressChanged)
  -> UserRepository.save(user)             (adapter JDBC)
  -> UserEventPublisher.publish(events)    (adapter: INSERT en la tabla outbox, MISMA transacción)
  == commit ==
  -> UserOutboxRelay (@Scheduled)          (lee la outbox, publica en Kafka, marca la fila)
```

- **El puerto de salida es uno solo: `UserEventPublisher`.** No existe un `OutboxEventStore`
  aparte: la outbox es un detalle del adaptador, y `OutboxUserEventPublisher` es simplemente su
  implementación, que escribe en la tabla en vez de hablar con Kafka. Añadir un segundo puerto
  filtraría el patrón de infraestructura hacia `application`.
- El caso de uso es la frontera transaccional, y el commit cubre `save` + `INSERT` en outbox. Sin
  eso, la atomicidad del patrón es solo una frase en el diseño.
- `<Concepto>OutboxRelay` publica con semántica *at-least-once*.
- Los consumidores deben ser idempotentes mediante `eventId` y una tabla `processed_events`.
- La clave Kafka es el id del agregado, para preservar el orden por agregado.
- Los contratos se versionan con envelope: `eventId`, `eventType`, `schemaVersion`, `occurredOn`,
  `aggregateId` y `payload`.

#### El orden de publicación lo garantiza una columna, no el id ni una fecha

La tabla `outbox` lleva una columna monotónica asignada por el motor, y el relay ordena por ella:

```sql
CREATE TABLE outbox (
    seq        BIGINT GENERATED ALWAYS AS IDENTITY,   -- orden de publicación
    id         UUID PRIMARY KEY,                      -- eventId del envelope
    ...
);
```

```sql
SELECT ... FROM outbox WHERE published_at IS NULL ORDER BY seq LIMIT :batchSize
```

Las dos alternativas que parecen equivalentes y no lo son:

- **Ordenar por el id (UUIDv7)** solo funciona mientras los ids sean v7, y ni siquiera del todo:
  `getTimeOrderedEpoch()` **no es monotónico dentro del mismo milisegundo** —la parte aleatoria se
  regenera en cada llamada—, así que dos filas insertadas en el mismo milisegundo ordenan al azar.
  Con la identidad en v4 (§9.1) deja de ordenar nada en absoluto.
- **Ordenar por una fecha** (`created_at`, `occurred_on`) es peor. `now()` en Postgres es el
  instante de **inicio de la transacción**: todas las filas escritas en la misma transacción
  empatan exactamente. Y bajo concurrencia el orden de los timestamps no es el orden de los
  commits —una transacción que empezó antes puede confirmar después—, así que un relay que ordene
  o avance un cursor por fecha se salta filas. Es el fallo clásico de las outbox con polling
  temporal, y no se arregla con `clock_timestamp()`.

> **Estado real (2026-08-10)**: `ProductOutboxRelay` y `OrderOutboxRelay` ordenan por `seq`
> desde `changelog-0003-outbox-seq.xml` (product-ms) y `changelog-0004-outbox-seq.xml`
> (order-ms). D-11 está cerrada.

Para MongoDB, la atomicidad de documento y outbox exige transacciones sobre un replica set. Si no
están disponibles, debe decidirse explícitamente entre habilitar replica set, usar Change Streams
o aceptar otra garantía documentada; no se debe simular atomicidad.

### 7.2 Recepción entrante

El consumidor es un adaptador de entrada:

```text
topic department-events
  -> DepartmentEventsConsumer
  -> valida envelope + JSON Schema, deduplica por eventId
  -> DepartmentChangedMapper -> SyncDepartmentCommand
  -> SyncDepartmentUseCase
  -> proyección local de DepartmentRef o regla de negocio
```

El consumidor no toca repositorios directamente y no contiene reglas de negocio. Debe validar el
schema, gestionar reintentos, enviar a DLQ los mensajes no recuperables e impedir reprocesados por
`eventId`.

## 8. REST, gRPC y cliente REST

- REST y gRPC son adaptadores de entrada equivalentes: traducen sus contratos al mismo puerto de
  entrada.
- **API-first**: el contrato va primero (`<micro>-api.yaml`, `.proto`), el plugin genera interfaces,
  DTOs y stubs, y el adaptador implementa lo generado. Nunca se edita el código generado ni se
  mantiene una segunda copia del contrato.
- `UserController` y `UserGrpcService` solo validan sintaxis, autentican, autorizan, mapean y
  traducen errores.
- `RestDepartmentCatalog` implementa `DepartmentCatalog`. Tiene timeout, límite de reintentos,
  trazabilidad y protección de circuito.
- **Se prefiere una proyección local recibida por Kafka** para datos de consulta frecuentes. El
  cliente REST se reserva para necesidades síncronas y justificadas.
- La seguridad se configura desde `bootstrap` y debe aplicarse de forma equivalente a REST y gRPC. En
  los micros Boot 4 la base la da `arqui-security-starter`
  ([conventions.md](conventions.md#plataforma-compartida-arqui-platform--bom--security-starter-fase-6)).

### 8.1 Dónde vive el contrato REST y qué partes de él son contrato

**El contrato REST vive en `<micro>-infrastructure-rest/src/main/resources/openapi/<micro>-api.yaml`.**

- **Ruta**: siempre `src/main/resources/openapi/`, dentro del submódulo de infraestructura
  terminado en `-rest`.
- **Nombre**: `<micro>-api.yaml` — `user-api.yaml`, `product-api.yaml`, `order-api.yaml`,
  `billing-api.yaml`, `notification-api.yaml`. Un nombre único por micro hace que el fichero sea
  identificable en un buscador de IDE, en un stack trace de codegen o al abrir varios contratos a
  la vez.

No se mueve a una carpeta `contracts/` de la raíz: el único consumidor de la spec es el plugin de
su propio build, `${project.basedir}` es robusto y una ruta `../../contracts/` no lo es. Y sobre
todo, no resolvería el problema que parece resolver — ver §8.2.

**La cumplen los cinco micros con spec.** catalog-ms queda fuera, como del resto de §0: su
contrato está en `catalog-infrastructure-api-rest/src/main/spec/openapi.yaml`.

**Cuatro partes del yaml se convierten en API pública del consumidor**, y por tanto son contrato
tanto como las rutas:

| En el yaml | En el código generado | Romperlo significa |
|---|---|---|
| `paths` | Las URLs que llama el cliente | Lo obvio |
| **`operationId`** | **El nombre del método**: `operationId: createProduct` → `createProduct(...)` | Renombrarlo cambia un método público en el repo del consumidor |
| **`tags`** | En cuántas clases se parte el cliente (`ProductsApi`, `PublishedProductsApi`) | Renombrar un tag reorganiza sus imports |
| **`servers`** | La URL base por defecto — **el primero de la lista gana** | El cliente apunta al sitio equivocado |

De ahí tres reglas:

1. **Cambiar un `operationId` o un `tag` es un cambio incompatible**, igual que borrar un campo
   obligatorio. Requiere versión nueva, no se hace "de paso". Hoy parece inocuo porque el único
   código generado es el servidor y el compilador avisa en el mismo commit; en cuanto exista un
   cliente generado, el aviso llega a otro repo y tarde.
2. **Toda operación lleva `operationId` explícito.** Sin él, el generador inventa nombres a partir
   de la ruta (`apiProductsIdGet`) que cambian sola con cualquier retoque de la URL. Hoy se cumple
   al 100 % en los cinco micros con spec.
3. **El primer `servers` es siempre el gateway**, porque es el único punto de entrada válido para
   un consumidor externo. El acceso directo al micro va después, marcado como desarrollo local.

### 8.2 Cuándo la spec deja de ser un fichero y pasa a ser un artefacto

Mientras el único que lee la spec sea el build de su propio micro, un fichero en el módulo es la
respuesta correcta. **El disparador para cambiar es que un segundo repositorio la necesite** —
típicamente para generar un cliente. Ese día hay tres caminos y dos son trampas:

| | Cómo | Por qué |
|---|---|---|
| ❌ | Copiar el yaml al repo del consumidor | Dos ficheros que empiezan idénticos y divergen en una semana, sin que nadie se entere hasta que falla |
| ❌ | Generar desde `http://…/v3/api-docs` | Ata el build a que haya un servicio arrancado, y consume la spec **derivada** que springdoc reconstruye de las anotaciones, no la fuente de verdad |
| ✅ | Publicar la spec como artefacto | El módulo que ya tiene el yaml lo empaqueta como `<micro>-api-spec` versionado; el consumidor lo declara como dependencia y apunta ahí su `inputSpec` |

El fichero **no se mueve** para hacer esto: se empaqueta desde donde está. Por eso adelantar la
mudanza a `contracts/` hoy no ahorraría nada mañana.

Lo que sí conviene saber de antemano, porque condiciona la spec: el generador produce clientes
para Java (`spring` con `library=spring-http-interface` da interfaces `@HttpExchange`, que es lo
que encaja con Boot 4), TypeScript y una cincuentena de lenguajes más. Verifica el nombre exacto
de la `library` contra la versión del plugin en uso antes de fijarlo en un POM.

#### Conviven dos specs, y solo una manda

Todos los micros llevan `springdoc-openapi-starter-webmvc-ui` **además** del generador. Eso
significa que hay dos documentos OpenAPI al mismo tiempo:

| | Qué es | Cómo se produce |
|---|---|---|
| `<micro>-api.yaml` del repo | **La fuente de verdad** | Escrito a mano. De él salen las interfaces que el controller implementa |
| `GET /v3/api-docs` | **Un derivado** | springdoc lo reconstruye en runtime escaneando las anotaciones de los beans |

Coinciden en casi todo, porque el controller implementa la interfaz generada y arrastra sus
anotaciones. Divergen en lo que un `@RestController` escrito a mano añade por su cuenta: hoy, en
todo el monorepo, hay exactamente uno — `JwksController` de user-ms, que expone
`/.well-known/jwks.json` y no aparece en `user-api.yaml`.

Reglas:

1. **Manda el `<micro>-api.yaml`.** `/v3/api-docs` es una comodidad de desarrollo para el Swagger UI;
   **nunca se le entrega a un consumidor como el contrato**, ni se usa como `inputSpec` de un
   generador (§8.2).
2. **Un endpoint que no está en el yaml no existe como API de negocio.** Si un `@RestController`
   a mano expone algo que los clientes van a usar, entra en el contrato. Si queda fuera a
   propósito, se escribe **en el javadoc de la clase**, como decisión y no como omisión — el
   patrón a seguir es el de `JwksController`:

   ```java
   /**
    * Publica la clave pública RSA en formato JWKS (RFC 7517) para que los demás
    * micros validen los JWT como resource servers estándar (jwk-set-uri).
    *
    * Endpoint técnico de infraestructura (como actuator): queda fuera del
    * contrato OpenAPI de negocio deliberadamente.
    */
   ```

   Un endpoint de infraestructura —JWKS, actuator, health— no pertenece al contrato de negocio.
   Lo que no vale es que la ausencia sea un descuido que nadie sepa explicar.
3. **`api-docs` y `swagger-ui` se apagan fuera de local.** Van habilitados en `application.yml`
   (son cómodos en desarrollo) y desactivados en `application-cloud.yml`:

   ```yaml
   # En cloud se deshabilita la documentación API por seguridad
   springdoc:
     api-docs:
       enabled: false
     swagger-ui:
       enabled: false
   ```

   Lo cumplen los 6 micros. user-ms era el único que se lo había saltado —y siendo el emisor de
   los tokens, el que menos podía permitírselo—; corregido el 2026-08-09.

### 8.3 Validación por frontera

La validación se realiza en la capa que posee la información necesaria:

| Frontera | Responsabilidad |
|---|---|
| REST y gRPC | Validar sintaxis: campos requeridos, tipos, formatos, tamaños y límites del contrato antes de crear un `Command`. |
| Kafka entrante | Validar envelope, versión y JSON Schema del mensaje antes de crear un `Command`. |
| Dominio | Proteger invariantes con constructores, factorías y métodos del agregado, por ejemplo formato de `Email` o transiciones de `UserStatus`. |
| Aplicación | Resolver reglas que necesitan puertos, por ejemplo comprobar que el email no existe o que el departamento está disponible. |
| Persistencia | Mantener restricciones finales de integridad, por ejemplo un índice único para email, y traducir sus conflictos. |

Una validación de sintaxis no sustituye una invariante de dominio. De forma equivalente, el
dominio no recibe DTOs, mensajes Kafka ni anotaciones de validación de frameworks.

### 8.4 Mappers

Los mappers viven exclusivamente junto al adaptador de infraestructura que traduce:

| Adaptador | Traducción permitida |
|---|---|
| REST | DTO request → `Command`; `View` o `Result` → DTO response |
| gRPC | Mensaje Protobuf → `Command`; `View` o `Result` → mensaje Protobuf |
| Kafka entrante | Mensaje externo → `Command` del caso de uso consumidor |
| Kafka saliente | Evento de dominio → mensaje definido por el contrato publicado |
| JPA/JDBC/MongoDB | Entidad, fila o documento ↔ agregado y Value Objects |

Un mapper no aplica reglas de negocio, no consulta puertos, no establece valores por defecto de
negocio y no se ubica en `domain` ni `application`. Los adaptadores nunca exponen agregados,
entidades, documentos o mensajes Kafka como tipos de otra capa.

### 8.5 Excepciones y traducción de errores

`domain` lanza excepciones puras de invariantes o reglas de negocio, por ejemplo
`InvalidUserStateException`. `application` puede lanzar excepciones puras de caso de uso, por
ejemplo `UserNotFoundException`. Ninguna conoce HTTP, gRPC, Kafka, códigos de estado ni clases de
framework.

Cada adaptador de entrada traduce esas excepciones a su protocolo, **de forma centralizada**:

| Excepción | REST | gRPC |
|---|---|---|
| `<Concepto>NotFoundException` | `404 Not Found` | `NOT_FOUND` |
| Invariante de dominio / validación semántica | `400` o `422` | `INVALID_ARGUMENT` |
| Conflicto de estado o de `@Version` | `409 Conflict` | `FAILED_PRECONDITION` / `ABORTED` |
| No autenticado / sin permisos | `401` / `403` | `UNAUTHENTICATED` / `PERMISSION_DENIED` |
| `DependencyUnavailableException`, timeout | `503 Service Unavailable` | `UNAVAILABLE` / `DEADLINE_EXCEEDED` |
| No controlada | `500` sin detalle interno | `INTERNAL` sin detalle interno |

- REST lo hace en un único `RestExceptionHandler` (`@RestControllerAdvice`), con el DTO de error
  del contrato.
- gRPC lo hace en un único `GrpcExceptionInterceptor` (`ServerInterceptor`), **nunca con un
  `try/catch` por método**.
- Kafka aplica reintentos, envía a DLQ los mensajes no recuperables y preserva el `eventId` para
  idempotencia.

Los adaptadores de salida capturan excepciones técnicas de red, timeout, serialización o base de
datos y las convierten en excepciones puras definidas por aplicación, por ejemplo
`DependencyUnavailableException`.

Los detalles técnicos, trazas internas y datos sensibles no se exponen al cliente ni al mensaje de
error externo.

### 8.6 gRPC — solo catalog-ms

**Hoy el único micro con gRPC es `arqui-catalog-ms`** (REST :8083 + gRPC :9090), y es también el
micro que no sigue esta convención (§0). Por eso gRPC va aquí y no en la estructura canónica de
§3: no es el caso normal de este monorepo, y su única implementación existente **no es un buen
ejemplo**.

Lo que catalog-ms hace mal, para que no se copie:

- Traduce errores con `responseObserver.onError(e)` crudo en cada método: todo llega al cliente
  como `UNKNOWN`, con el mensaje interno dentro. No hay interceptor.
- Lleva `@Transactional(readOnly = true)` en el propio servicio gRPC.
- Invoca puertos que viven en `domain`, no en `application`.
- Pagina con `new Paginacion(0, Integer.MAX_VALUE)`: una decisión de negocio tomada en el
  adaptador, y una consulta sin cota.
- El `package` de sus `.proto` es el paquete Java interno del proveedor, sin versión.

Lo que sí hace bien y se conserva como convención: el módulo `-api-grpc`, el naming
`<Concepto>GrpcService` / `<Concepto>GrpcMapper`, un `.proto` por agregado más un `_common`, y el
módulo `-api-common` compartido con REST.

**Estructura del módulo:**

```text
<micro>-infrastructure-api-grpc/
├── pom.xml
└── src/main/
    ├── java/com/arqui/<contexto>/infrastructure/grpc/
    │   ├── service/<Concepto>GrpcService.java
    │   ├── mapper/<Concepto>GrpcMapper.java
    │   └── error/GrpcExceptionInterceptor.java
    └── proto/                               ← catalog-ms usa src/main/spec/
        ├── <contexto>_common.v1.proto
        └── <agregado>.v1.proto
```

**Reglas para código gRPC nuevo:**

1. **El `.proto` vive en el módulo que lo sirve** (`src/main/proto/`, la ruta que el plugin espera
   por defecto), igual que el `<micro>-api.yaml` vive en `-rest`. Un contrato, un fichero, un sitio.
2. **El `package` del proto es namespace público y desacoplado del `java_package`**:

   ```proto
   syntax = "proto3";

   package arqui.users.user.v1;              // contrato público, versionado

   option java_multiple_files = true;
   option java_package = "es.ugarrio.arqui.user.infrastructure.grpc.proto";  // detalle interno
   ```

   Poner el paquete Java del proveedor como `package` del proto —lo que hace catalog-ms— significa
   que renombrar un paquete interno rompe a todos los clientes, y deja sin camino de evolución a
   `v2`.
3. **Un `.proto` por agregado**, más un `<contexto>_common.v1.proto` para tipos compartidos. Nunca
   un proto monolítico.
4. **Evolución**: `snake_case` en campos, verbos `Get`/`List`/`Create`/`Update`/`Delete`, números
   de campo nunca reutilizados (`reserved` al borrar), campos nuevos siempre opcionales. Un cambio
   incompatible es un `v2` que convive con el `v1`.
5. **Errores centralizados** en `GrpcExceptionInterceptor` según la tabla de §8.5, con detalles
   estructurados en `google.rpc.ErrorInfo` vía `Metadata`. No se define un `ProblemDetail` propio
   en el proto: es un calco de HTTP que gRPC ya resuelve.
6. **Paginación por `page_token` + `page_size`** (estilo AIP-158), no offset. Un adaptador nunca
   decide "tráelo todo": `Integer.MAX_VALUE` como tamaño de página es una decisión de negocio en
   el sitio equivocado y una consulta sin cota.
7. **Sin `@Transactional` en el servicio gRPC**: la frontera transaccional se pone en `bootstrap`
   alrededor del puerto (§10).
8. **`grpc.health.v1.Health` habilitado** para los probes; *server reflection* solo en el perfil
   `local` (para `grpcurl`), nunca en cloud.
9. **Observabilidad por Micrometer Observation**, no por `grpc-census` a mano.

## 9. Persistencia: selección de tecnología

Para almacenamiento relacional se comparan Spring Data JPA (Hibernate), Spring Data JDBC y Spring
JDBC (`JdbcClient` / `NamedParameterJdbcTemplate`). No hay una opción ganadora en todos los casos:
la elección depende del tipo de carga, el control requerido sobre SQL, la complejidad del modelo y
el volumen de datos.

| Tecnología | Rendimiento y memoria | Consultas complejas y mapeo | Relaciones |
|---|---|---|---|
| Spring Data JPA (Hibernate) | Medio/bajo y carga de memoria alta por la gestión del `Persistence Context`, proxies y caché de primer nivel. | El mapeo es automático, pero hay que controlar `JOIN FETCH` o Entity Graphs para evitar N+1 y no cargar resultados masivos en el contexto de persistencia. | Dinámicas mediante carga lazy o eager. |
| Spring Data JDBC | Alto, sin proxies, lazy loading ni contexto de persistencia que siga cambios; materializa objetos directos e inmutables. | `@Query` permite SQL nativo y mapeo ligero por nombres de columna. Para reportes, mapear a DTOs planos evita reconstruir agregados grandes. | Rígidas y orientadas al agregado completo. |
| Spring JDBC | Máximo control y consumo mínimo de memoria, sin estado de persistencia ni ORM. | El SQL se envía al driver tal como se escribe; `RowMapper` o `ResultSetExtractor` dan control total, a costa de mapearlo manualmente. | Se tratan como datos planos y se agrupan manualmente. |

Seleccionar Spring JDBC cuando predominan reportes pesados, analítica o SQL avanzado del motor.
Seleccionar Spring Data JDBC para una arquitectura limpia y moderna que necesita repositorios para
el CRUD diario y SQL nativo para lecturas complejas. Seleccionar JPA para aplicaciones CRUD
tradicionales con pocas consultas críticas, cuando la velocidad de desarrollo y el mapeo de
relaciones compensan su sobrecarga.

**En este monorepo, los micros nuevos usan Spring Data JDBC** (decisión 2026-07-06). Bajar a SQL a
mano es legítimo en casos acotados → tabla por micro en
[architecture.md § Persistencia](architecture.md#persistencia).

MongoDB sigue siendo una alternativa para agregados documentales, esquemas evolutivos y acceso por
documento, pero queda fuera de esta comparativa relacional. En todos los casos, `EntityManager`,
`JpaRepository`, `JdbcClient`, `RowMapper`, `MongoTemplate`, documentos y anotaciones de
persistencia son detalles de `infrastructure`: no se filtran hacia `domain` ni `application`.

La elección se registra en ADR. Un microservicio no adopta varias tecnologías de persistencia por
anticipación (§3.2); las alternativas se aíslan en adaptadores para que un cambio de tecnología no
afecte al dominio ni a los casos de uso.

### 9.1 Identificadores: UUID v7, generado en el dominio

La identidad se genera en dominio, no en la base de datos. El agregado o su factoría crea `UserId`
antes de persistirse, con **`UuidCreator.getTimeOrderedEpoch()`**:

```java
public record UserId(UUID value) {

    public UserId {
        if (value == null) throw new InvalidUserDataException("El identificador es obligatorio");
    }

    public static UserId newId() {
        return new UserId(UuidCreator.getTimeOrderedEpoch());   // v7, RFC 9562
    }

    public static UserId of(String raw) { /* … */ }
}
```

**Por qué v7** (decisión 2026-08-11, revoca la del 2026-08-09 que había optado por v4 del JDK):

- **Es el estándar vigente.** UUIDv7 se formalizó en la **RFC 9562** (mayo 2024); v4 dejó de ser
  el default razonable para claves primarias nuevas.
- **Localidad en el índice.** Los 48 bits altos son el epoch en milisegundos, así que las
  inserciones caen al final del B-tree en vez de dispersarse. **No está medido en este producto** y
  a esta escala probablemente no sea observable: se adopta como default sensato, no como
  optimización con un número detrás. No lo cites como justificación de nada.
- **Una sola regla.** Los 6 micros y sus 9 VOs de identidad ya son v7. Mantener v4 para lo nuevo
  significaba dos generaciones de ids conviviendo según la fecha en que se creó el agregado, y una
  convención sin un solo ejemplo en el repo.

**Lo que v7 NO te da, y conviene tener claro: un orden fiable.**
`getTimeOrderedEpoch()` **no es monotónico dentro del mismo milisegundo** —la parte aleatoria se
regenera en cada llamada—, así que dos ids emitidos en el mismo ms ordenan al azar. **Nunca
ordenes por el id**: si necesitas orden, usa una columna dedicada (`seq`), como hacen los relays
de outbox desde D-11 → [§7.1](#71-publicación-saliente-transactional-outbox).

**Costes que se aceptan a sabiendas:**

- **`domain` no queda 100% JDK.** v7 no existe en la API estándar ni en Java 25, así que el módulo
  de dominio depende de `com.github.f4b6a3:uuid-creator` y su regla ArchUnit lleva la excepción
  `com.github.f4b6a3..` junto a `java..`. Es la única dependencia de terceros admitida en
  `domain` — no abre la puerta a ninguna otra (Lombok, en concreto, sigue prohibido ahí).
- **El id publica cuándo se creó el registro.** El `sub` del JWT es el `userId`, así que la fecha
  de alta de una cuenta viaja legible en cada access token. Se acepta: en este producto no es un
  dato sensible. Si algún día lo fuera, la solución es dejar de usar el `userId` como `sub`, no
  cambiar el formato del id.
- **Depende del reloj**: un salto de NTP hacia atrás desordena (no rompe: la unicidad la sostiene
  la parte aleatoria, no el timestamp).

**`catalog-ms` es la excepción** y no es deuda: su dominio no genera identidad (masterdata de clave
natural, ver más abajo), así que no lleva `uuid-creator` y su regla ArchUnit sí puede exigir
`only java..` sin asteriscos.

Reglas que no cambian:

- **Prohibido**: secuencias, claves autoincrementales (`@GeneratedValue`, `SERIAL`) o ids
  asignados por el adapter **como identidad de un agregado o de cualquier clase de dominio**.
  Sin excepciones desde que D-10 se cerró (`StockMovementId`, 2026-08-11).
- **Efecto de segundo orden**: como el `@Id` lo asigna el dominio, Spring Data JDBC no puede
  deducir INSERT vs UPDATE por "id nulo" — lo decide por `@Version`. En los agregados mutables el
  `@Version` no es opcional.
- **Excepción legítima**: masterdata de clave natural (códigos oficiales de normativa, como en
  catalog-ms). El id viene del dato, no del sistema.
- Tablas que **no** son agregados (outbox, `processed_events`, auditoría) generan su PK en el
  adapter: no tienen identidad de dominio, y para ellas una columna `IDENTITY` suele ser mejor
  opción que un UUID (§7.1).
- Nombre de la factoría: `newId()` en los micros más recientes, `generate()` en user-ms,
  notification-ms y billing-ms. Para código nuevo, **`newId()`**.

### 9.2 Migraciones: el esquema es del adaptador, la activación es de `bootstrap`

El reparto, y las tres piezas van cada una en un sitio distinto a propósito:

| Pieza | Dónde | Por qué |
|---|---|---|
| **Changelogs** | `<micro>-infrastructure-persistence-jdbc/src/main/resources/db/` | El DDL es la definición física de lo que mapea el adaptador. Fuera de él nadie sabe que existen tablas; ponerlo en `bootstrap` metería conocimiento de columnas en el composition root |
| **Dependencia** | el mismo módulo: **`spring-boot-starter-liquibase`** | Va con los changelogs, nunca separada |
| **Activación** | `<micro>-bootstrap/src/main/resources/application*.yml` → `spring.liquibase.*` | Es configuración de despliegue: qué changelog, qué `contexts` por entorno, habilitado o no |

| **Separación por entorno** | `contexts` en cada `application-<profile>.yml` | Un solo master para todos los entornos; lo que cambia son los datos, no el esquema |

`domain` y `application` no se enteran de nada de esto.

**Un `db.changelog-master.xml`, no un agregador por entorno.** El esquema es el mismo en local y
en producción; mantener `changelog-dev/pre/pro.xml` en paralelo solo añade la posibilidad de
olvidarse de uno y que dos entornos diverjan sin aviso. Las diferencias son de **datos** y se
resuelven con `context="local"` en el changeset.

**Declara `contexts` en cada profile aunque hoy no filtre nada.** Vacío significa *ejecutar
TODO*: sin esa línea, la primera semilla `context="local"` que alguien añada llegará también a
producción, y el changeset se marcará como aplicado correctamente.

**`spring-boot-starter-liquibase`, nunca `liquibase-core` a secas.** En Boot 4 la
autoconfiguración se sacó de `spring-boot-autoconfigure` y vive en `spring-boot-liquibase`; con
solo `liquibase-core`, **`spring.liquibase.*` se ignora en silencio y el esquema nunca se crea**.
El starter arrastra las dos piezas y hace el fallo imposible. Le pasó a notification-ms hasta
2026-08-10. En micros Boot 3 (user-ms) el starter no existe y `liquibase-core` es correcto.

**Los ITs ejecutan las migraciones reales**, no una copia del esquema a mano: al vivir el
changelog en el mismo módulo, basta con apuntar `spring.liquibase.change-log` en el
`src/test/resources/application.yml` del módulo. Un `schema-test.sql` paralelo es un duplicado que
diverge — solo se admite en tests que no levantan contexto Spring, y acotado a las tablas que
tocan.

**Cada micro tiene un `LiquibaseMigrationsIntegrationTest`** en su módulo de persistencia:
Postgres limpio con Testcontainers, master completo aplicado, y comprobación de tablas, recuento
de `DATABASECHANGELOG` y lock liberado. Es lo que impide que un changeset roto llegue a una base
de datos real.

**No renombres las rutas de los `<include>` al mover changelogs entre módulos.** El valor del
atributo `file` es lo que Liquibase guarda en `DATABASECHANGELOG.FILENAME`; si cambia, considera
los changesets como nuevos y los reejecuta contra bases que ya los tienen. Mover
`src/main/resources/db/` de un módulo a otro **no** cambia la ruta de classpath: por eso es seguro.

Un changeset nunca se edita después de aplicarse. Política completa y comandos en
[liquibase.md](liquibase.md).

### 9.3 Auditoría — decidido, pendiente de aplicar

> **Estado: decisión tomada el 2026-08-09, se implementa en la próxima fase. Hoy no existe.** No
> hay `@EnableJdbcAuditing`, ni `@CreatedDate`, ni `AuditorAware`, ni una sola columna `created_by`
> en el monorepo. Lo que hay son columnas de fecha ad-hoc, distintas en cada micro. Mientras esta
> sección diga "pendiente", **no la des por convención vigente**.

**Qué NO es auditoría.** `paidAt`, `shippedAt`, `issuedAt`, `expiresAt`, `discontinuedAt` son
**estado del agregado**: invariantes de negocio que vive en `domain` y las escribe el `Clock`
inyectado. No se tocan ni se mueven a la auditoría.

**Alcance decidido**: cuatro campos —cuándo y quién— como Value Object embebido en la entidad de
persistencia, rellenados por Spring Data JDBC Auditing.

```java
public record AuditInfo(Instant createdAt, Instant updatedAt,
                        String createdBy, String updatedBy) {}

public record ProductEntity(@Id UUID id,
                            /* … */
                            @Version long version,
                            @Embedded(onEmpty = USE_NULL) AuditInfo audit) {}
```

- Vive en `infrastructure/persistence/`. **El dominio no la ve**: nadie decide una regla de
  negocio con "cuándo se escribió la fila".
- `AuditorAware` se enchufa al `CurrentUser` del `arqui-security-starter` (el `sub` del JWT
  validado, nunca la cabecera `x-user-id`).
- **Procesos sin usuario** —consumidores Kafka, relay de outbox, `@Scheduled`— escriben un
  auditor convencional `system`, no `null`. Un `created_by` vacío es indistinguible de un bug.
- **Qué entidades la llevan**: los agregados mutables. Los insert-only (`invoice`) solo necesitan
  la mitad de creación. Las tablas que no son agregados (`outbox`, `processed_events`,
  `stock_movement`) quedan fuera: ya tienen sus propias marcas temporales y no las toca un usuario.

**Dos verificaciones antes de escribir nada de la fase**, porque las dos decisiones pueden no
componer:

1. **¿Spring Data Auditing detecta `@CreatedDate` dentro de un tipo `@Embedded`?** Los metadatos de
   auditoría se resuelven sobre las propiedades del agregado raíz, y es plausible que no
   desciendan al embebido. *Plan B si no*: las cuatro anotaciones van sueltas en la entidad y
   `AuditInfo` se queda solo como agrupador en el mapper.
2. **¿Funciona sobre records inmutables?** Spring Data soporta entidades inmutables, pero la
   escritura de un valor auditado exige construir una copia. Hay que confirmarlo con un test de
   integración real, no con la documentación. *Plan B si no*: rellenar los cuatro campos en el
   `PersistenceMapper`, asumiendo el coste de que sea manual.

Ninguna de las dos se resuelve leyendo: se resuelven con un test contra Postgres en Testcontainers,
y es la primera tarea de la fase.

## 10. Transacciones, seguridad y observabilidad

- **La aplicación define la unidad de atomicidad**: cada caso de uso mutador determina qué
  llamadas a puertos deben confirmar o revertir juntas. Las consultas son de solo lectura y no
  abren transacciones innecesarias.
- **`bootstrap` materializa esa frontera** con un proxy transaccional alrededor del puerto de entrada.
  Los casos de uso no usan `@Transactional` ni conocen el mecanismo técnico.

La implementación de referencia es
[`BeanConfiguration` de product-ms](../arqui-product-ms/arqui-product-ms-bootstrap/src/main/java/com/arqui/product/bootstrap/config/BeanConfiguration.java):

```java
@Bean
public RegisterUserUseCase registerUserUseCase(UserRepository userRepository,
                                               UserEventPublisher eventPublisher,
                                               Clock clock,
                                               PlatformTransactionManager transactionManager) {
    return transactional(new RegisterUserUseCaseImpl(userRepository, eventPublisher, clock),
            RegisterUserUseCase.class, transactionManager);
}

/**
 * Proxy con TransactionInterceptor (PROPAGATION_REQUIRED): equivale a @Transactional en cada
 * método del puerto, sin acoplar application a Spring.
 */
private static <T> T transactional(T target, Class<T> port, PlatformTransactionManager txManager) {
    var attributeSource = new MatchAlwaysTransactionAttributeSource();
    attributeSource.setTransactionAttribute(
            new DefaultTransactionAttribute(TransactionDefinition.PROPAGATION_REQUIRED));
    var proxyFactory = new ProxyFactory(target);
    proxyFactory.setInterfaces(port);
    proxyFactory.addAdvice(new TransactionInterceptor(txManager, attributeSource));
    return port.cast(proxyFactory.getProxy());
}
```

**Por qué el proxy y no un simple `@Bean`**: la transacción debe cubrir el `save` del agregado
**y** la escritura de la outbox en el mismo commit. Un lambda `TransactionTemplate` alrededor del
puerto solo funciona si el puerto tiene un único método; el proxy vale para cualquiera.

Consecuencias al añadir un caso de uso:

- Un caso de uso que **no** muta estado se declara **sin proxy** (consulta simple).
- Un caso de uso invocado **dentro** de otro (por ejemplo, el canje de un cupón dentro del
  checkout) va **sin proxy propio**: hereda la transacción del llamante.
- Un `SELECT … FOR UPDATE` **exige** transacción activa; sin ella el lock se suelta al acabar la
  sentencia y no serializa nada. Si tu adapter toma locks, el caso de uso que lo llama tiene que
  estar envuelto. El adapter no confía en que quien lo llame lo recuerde: comprueba
  `TransactionSynchronizationManager.isActualTransactionActive()` al entrar y lanza si no hay
  transacción — así el olvido revienta en el primer test, no como sobreventa intermitente en
  producción (`JdbcStockItemRepository`, `JdbcCouponRepository`, `JdbcInvoiceNumberSequence`).
- `MatchAlwaysTransactionAttributeSource` aplica `PROPAGATION_REQUIRED` a **todos** los métodos
  del puerto, sin distinción. Es correcto mientras el puerto tenga un método, o varios con la
  misma necesidad transaccional — el caso de hoy: `ResolveCouponRedemptionUseCase` (`confirm`,
  `release`) y `GetInvoiceUseCase` (`byId`, `byOrderId`) no llevan proxy, así que el "todo o
  nada" no se materializa. Si algún día un puerto mezcla un método que debe abrir transacción
  con otro que no, `MatchAlways` deja de servir: la salida es
  `NameMatchTransactionAttributeSource` (atributo por nombre de método) dentro del mismo
  `transactional()`, no un mecanismo nuevo.

Quién lo cumple hoy: product-ms, order-ms y billing-ms. user-ms declara los beans en `bootstrap` pero
sin proxy transaccional. notification-ms declara los beans en `bootstrap` (sin `@Service`, D-1
cerrada) y **tampoco** lleva proxy transaccional — pero por diseño, no por desviación: sus casos
de uso intercalan I/O externo real (proveedor de email/SMS, REST a user-ms) entre los `save()`,
y envolver eso en una transacción de BD retendría una conexión del pool mientras se espera a un
tercero. `transactional(...)` solo tiene sentido cuando todo el trabajo del caso de uso es
repositorio puro, que es justo lo que notification-ms no es.

Seguridad y observabilidad:

- La autenticación y autorización se aplican en adaptadores de entrada o filtros configurados
  desde `bootstrap`; en los micros Boot 4, sobre `arqui-security-starter`.
- Los logs no contienen PII: ni contraseñas, ni tokens, ni emails, ni direcciones, ni payloads
  volcados. IDs de negocio y magnitudes.
- REST, gRPC, Kafka y cliente REST propagan `traceId` y `correlationId` (Micrometer Baggage, sin
  filtros propios en los micros).
- Health checks, métricas y trazas se configuran en `bootstrap` e infraestructura →
  [observability.md](observability.md).

## 11. Pruebas y controles obligatorios

| Nivel | Objetivo | Herramientas |
|---|---|---|
| Dominio | Invariantes del agregado y Value Objects | JUnit sin Spring ni mocks |
| Aplicación | Orquestación, errores y puertos con dobles de prueba | JUnit y fakes en memoria |
| Adaptador | Mapeo, consultas y contratos de cada tecnología | Testcontainers, MockWebServer |
| API | Contrato, seguridad y traducción de errores | Tests de contrato OpenAPI/gRPC |
| Mensajería | Outbox, idempotencia, reintentos y DLQ | Kafka + Testcontainers |
| Arquitectura | Dirección de dependencias y nomenclatura | ArchUnit en `<micro>-bootstrap` |

Antes de integrar un cambio se ejecutan las pruebas del microservicio con la versión de JDK
definida en su POM, junto con los controles de formato y análisis estático configurados.

> Testcontainers en local requiere `DOCKER_HOST` y `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE`
> apuntando al socket de Rancher Desktop; sin eso los ITs no arrancan.

## 12. Instrucciones operativas para IA

Al crear o modificar un microservicio:

1. Identifica el bounded context y el Aggregate Root antes de crear paquetes o clases.
2. Crea o modifica primero el modelo de dominio y sus pruebas: Value Objects inmutables como
   records con validación en el compact constructor, `DomainPolicy` puras e identificadores
   **UUIDv7 (`UuidCreator.getTimeOrderedEpoch()`)** generados en dominio (§9.1).
3. Define puertos por capacidad de negocio en `application/port/in` y `application/port/out`.
   Nunca en `domain`.
4. Valida sintaxis y contratos en REST, gRPC o Kafka; protege invariantes en dominio; resuelve en
   aplicación las reglas que requieren puertos.
5. Mantén `application` libre de Spring. El caso de uso define la unidad de atomicidad; `bootstrap`
   aplica la transacción con el proxy de §10.
6. Implementa cada tecnología como un adaptador en `infrastructure`, con sus mappers al lado.
   Nombra los adaptadores de salida `<Tecnología><NombreDelPuerto>`.
7. Registra eventos mediante Outbox cuando el cambio de estado tenga consumidores externos, con un
   único puerto `<Concepto>EventPublisher`.
8. Traduce excepciones de forma centralizada: `RestExceptionHandler` para REST,
   `GrpcExceptionInterceptor` para gRPC, reintento/DLQ para Kafka. Nunca `try/catch` por método.
9. Conecta dependencias, transacciones, perfiles, migraciones y seguridad exclusivamente desde
   `bootstrap`.
10. No dupliques reglas de negocio en controller, consumidor Kafka, servicio gRPC, cliente REST,
    entidad ni documento.
11. No introduzcas un mediador, bus de comandos o abstracción adicional sin una necesidad concreta
    documentada.
12. Actualiza ArchUnit, pruebas de contrato y documentación cuando añadas un puerto, adaptador o
    evento.
13. Antes de commitear un `.md` con diagramas Mermaid: `python3 scripts/check-mermaid.py`.

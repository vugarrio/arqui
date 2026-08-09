# Convenciones comunes — Monorepo `arqui`

Reglas que aplican a **todos** los proyectos. Un hecho, una fuente: los micros enlazan aquí,
no copian. Si un micro se desvía, su `docs/decisions.md` debe decir por qué.

## Heterogeneidad de stack (deliberada)

| Micro | Java | Spring Boot | Por qué |
|---|---|---|---|
| arqui-user-ms | 21 | 3.5.x | línea conservadora/LTS: referencia de lo que corre hoy en producción corporativa |
| arqui-catalog-ms | 25 | 4.0.x | línea adelantada: valida la convivencia de Boot 4 en el mismo producto |
| arqui-notification-ms | 25 | 4.0.x | ídem catalog |
| arqui-product-ms | 25 | 4.1.x | primer micro nuevo de la tienda: valida Boot 4.1 en convivencia con el 4.0.x de catalog/notification |
| arqui-order-ms | 25 | 4.1.x | segundo micro nuevo: mismo Boot 4.1 que product-ms, dominio más rico del monorepo |
| arqui-billing-ms | 25 | 4.1.x | tercer micro nuevo (fase 4): consumidor puro de `OrderPaid`, agregado insert-only |

Esto es un monorepo de referencia: la convivencia de versiones es **intencional** (probar
migraciones y coexistencia), no deuda. `start-all.sh` gestiona los dos JAVA_HOME (los micros
Boot 4.x comparten JDK 25 aunque difieran en versión de Boot).

## Arquitectura hexagonal multi-módulo (los 6 micros)

```
arqui-<micro>/
├── *-domain/          ← Java PURO, cero framework
├── *-application/     ← ports (in/out) + casos de uso; depende solo de domain
├── *-infrastructure/  ← POM agregador con UN SUBMÓDULO POR ADAPTER (ver abajo)
│   ├── *-infrastructure-persistence/ · *-infrastructure-rest/ · *-infrastructure-messaging/ · …
└── *-boot(strap)/     ← único JAR ejecutable
```

- **Infrastructure en submódulos (decisión PO 2026-07-11, los 6 micros)**: un submódulo por
  adapter/capacidad (`-persistence`, `-rest`, `-messaging`, y los propios de cada micro:
  `-security` en user-ms, `-channels` en notification-ms, `-api`/`-cart`/`-payment`/`-scheduling`
  en order-ms, `-pdf` en billing-ms…). El POM `-infrastructure` es solo agregador. Los paquetes Java no cambian por
  trocear. Codegen OpenAPI en `-rest`, o extraído a `-api` si varios submódulos consumen los
  DTOs (order-ms). Dependencias entre submódulos: unidireccionales, sin ciclos.
- El compilador es la policía: las dependencias entre módulos van en una sola dirección.
- **Naming Ports & Adapters estricto**: `XxxRepository` (port out), `XxxUseCase` (port in),
  `JpaXxxRepository`/`JdbcXxxRepository` (adapter out según el micro). Prohibido: `Dao`,
  `IXxxService`, `XxxServiceImpl`, y cualquier mediator/bus de comandos-queries.
- **Ports en `application`, nunca en `domain`** (domain = solo modelo puro + eventos +
  excepciones): estilo `arqui-user-ms`, adoptado como convención de los micros nuevos —
  ver [../.claude/agents/dev-backend-boot4.md](../.claude/agents/dev-backend-boot4.md) y
  [../arqui-product-ms/docs/design.md](../arqui-product-ms/docs/design.md).

### Composition root: los casos de uso no llevan anotaciones Spring

En product-ms, order-ms y billing-ms los `XxxUseCaseImpl` **no llevan `@Service` ni
`@Transactional`**: son clases planas con constructor. Es `BeanConfiguration` en `boot` quien
los declara como `@Bean` y quien pone la **frontera transaccional**, materializándola con un
`ProxyFactory` + `TransactionInterceptor` (`PROPAGATION_REQUIRED`) — equivale a `@Transactional`
en cada método del port, sin que `application` dependa de Spring. Referencia:
[BeanConfiguration de product-ms](../arqui-product-ms/arqui-product-ms-boot/src/main/java/com/arqui/product/boot/config/BeanConfiguration.java).

Por qué el proxy y no solo el `@Bean`: la transacción debe cubrir el `save` del agregado **y**
la escritura de la outbox en el mismo commit (garantía del patrón Outbox). Sin el interceptor,
la atomicidad sería una frase en el diseño.

Consecuencias que hay que respetar al añadir un caso de uso:

- Un use case que **no** muta estado se declara sin proxy (consulta simple).
- Un use case que se invoca **dentro** de otro (p. ej. canje de cupón dentro del checkout) va
  sin proxy propio: hereda la transacción del llamante.
- Un `SELECT … FOR UPDATE` **exige** transacción activa; sin ella el lock se suelta al acabar
  la sentencia y no serializa nada. Si tu adapter toma locks, el use case que lo llama tiene
  que estar envuelto.

notification-ms **no** sigue este patrón todavía (usa `@Service` en `application`) →
[deuda D-1](technical-debt.md#d-1--notification-ms-no-cumple-la-convención-de-capa-de-aplicación).

### Identidad: la genera el dominio, con UUID v7

La identidad de un agregado **la crea el dominio antes de persistir**, nunca la BD ni el
adapter. Un record como Value Object con factoría estática, validación en el compact
constructor y `UuidCreator.getTimeOrderedEpoch()` de la librería aprobada
(`com.github.f4b6a3:uuid-creator`, la única dependencia externa que el ArchUnit permite en
`domain` junto a `java..`):

```java
public record ProductId(UUID value) {
    public ProductId {
        if (value == null) throw new InvalidProductDataException("El identificador es obligatorio");
    }
    public static ProductId newId() {
        return new ProductId(UuidCreator.getTimeOrderedEpoch());   // UUID v7
    }
    public static ProductId of(String raw) { /* … */ }
}
```

- **v7 y no v4**: los 48 bits de timestamp iniciales hacen que las inserciones caigan al final
  del índice B-tree en vez de dispersarse. `UUID.randomUUID()` (v4) fragmenta el índice — no
  se usa en ningún punto del monorepo, y no debe empezar a usarse.
- **Prohibido**: secuencias, claves autoincrementales (`@GeneratedValue`, `SERIAL`) o ids
  asignados por el adapter como identidad de un agregado. Hoy no hay ni una sola ocurrencia.
- **Efecto de segundo orden**: como el `@Id` lo asigna el dominio, Spring Data JDBC no puede
  deducir INSERT vs UPDATE por "id nulo" — lo decide por `@Version`. Por eso en los agregados
  mutables el `@Version` no es opcional.
- **Excepción legítima — masterdata de clave natural**: catalog-ms identifica sus catálogos
  (tipos de vía, provincias, países) con el **código oficial** `String` de la normativa. El id
  viene del dato, no del sistema; generar un UUID ahí destruiría la clave útil. Sigue sin
  haber secuencia ni autoincremental.
- Tablas que **no** son agregados (outbox, `processed_events`, auditoría) pueden generar su PK
  en el adapter: no tienen identidad de dominio.

Nombre de la factoría: `newId()` en los micros más recientes, `generate()` en user-ms,
notification-ms y billing-ms. Para código nuevo, **`newId()`**.

## Raíces de paquete (estado real, aún sin unificar)

| Micro | Raíz |
|---|---|
| user-ms | `com.empresa.user` |
| catalog-ms | `io.github.icesoft` |
| notification-ms | `com.empresa.notification` |
| product-ms | `com.arqui.product` |
| order-ms | `com.arqui.order` |
| billing-ms | `com.arqui.billing` |

Cuatro raíces distintas por origen histórico (las tres primeras) o por ser la convención
**objetivo** elegida para los micros nuevos (`com.arqui.<contexto>`, ver `product-ms` y
`order-ms`). Al crear código nuevo, **respeta la raíz del micro donde trabajas**; la
unificación de las raíces antiguas sería una migración aparte, no un efecto lateral de otra
tarea.

## API-first

1. Primero el contrato: `openapi.yaml` (REST) o `.proto` (gRPC).
2. El plugin de build genera interfaces y DTOs.
3. El controller implementa la interfaz generada — nunca se edita lo generado.

## Plataforma compartida (`arqui-platform/` — BOM + security-starter, fase 6)

La forma canónica de consumir capacidades transversales en los micros Boot 4. Hoy la
familia tiene un único starter (`arqui-security-starter`); el BOM ya está pensado para
crecer:

- **Importar `arqui-platform-bom`** en el `dependencyManagement` y declarar los starters
  **SIN versión** — un micro nunca fija versiones de la familia por su cuenta; se sube de
  versión de plataforma cambiando solo la del BOM.
- **`arqui-security-starter`**: resource server JWT contra el JWKS de user-ms, converter
  de roles único (claim `roles`, ya con `ROLE_`) y `CurrentUser` (identidad SIEMPRE del
  `sub` del token validado — `x-user-id` es solo traza del gateway). El chain por defecto
  del starter cubre al micro sin reglas propias; **un chain propio solo se justifica con
  matchers por rol o entry points propios** (order-ms, product-ms, billing-ms) y aun así
  inyecta el converter del starter, nunca lo reimplementa.
- La observabilidad NO es un starter (se implementó y se descartó, decisión PO
  2026-07-20): sigue el patrón por-micro de [observability.md](observability.md).
- **Regla de oro: un starter = una capacidad transversal.** Nada de dominio, DTOs de
  negocio ni utilidades "ya que estamos" — eso vive en el micro que lo necesita.
- Build: `arqui-platform` se instala (`mvn install`) ANTES que los micros
  ([arqui-platform/README.md](../arqui-platform/README.md)).

**Quién lo adopta hoy** (fase 6, 2026-07-20): notification-ms, order-ms, product-ms y
billing-ms. Fuera, con motivo:

| Servicio | Por qué no | Cuándo |
|---|---|---|
| user-ms | Boot 3.5, y además es el **emisor** del token, no un resource server | cuando migre a Boot 4 |
| gateway | WebFlux; el starter es servlet-only (`@ConditionalOnWebApplication(SERVLET)`) | haría falta una variante reactiva, hoy para un único consumidor |
| **catalog-ms** | **DEUDA, no decisión** | ver abajo |

> **Deuda: catalog-ms mantiene el converter duplicado.** Es servlet y es Boot 4, así que
> cumple los requisitos del starter, pero la fase 6 lo dejó fuera **por omisión** — no
> aparecía ni en el alcance ni en el "fuera de alcance" de su plan. Sigue con su copia
> literal del `JwtGrantedAuthoritiesConverter` (claim `roles`, prefijo `""`) en su
> `SecurityConfig`: exactamente la divergencia que el starter existe para evitar.
>
> **No es un cambio de una línea**: catalog va en Boot **4.0.6** (Spring Security 7.0.5) y
> el starter se compila contra Boot 4.1 (Security 7.1.0) — hay que comprobar la
> compatibilidad binaria, no darla por hecha. Como catalog es también el único servicio
> que falta en LGTM, y por el mismo motivo (Boot 4.0/SDK OTel 1.55, ver
> [observability.md](observability.md)), lo sensato es **agrupar los tres trabajos**: subir
> catalog-ms a Boot 4.1, adoptar el security-starter e instrumentarlo, en ese orden.

## Perfiles de configuración (los 3+ micros)

Cada micro estructura su configuración en tres capas de Spring profiles:

| Fichero | Contenido | Regla |
|---|---|---|
| `application.yml` | Lo **común e invariante**: nombre de app, puertos, virtual threads, serialización, actuator | Sin URLs de infraestructura ni credenciales |
| `application-local.yml` | Desarrollo local: URLs `localhost` (Postgres, Redis, Kafka, mailpit), credenciales de dev | Perfil por defecto al arrancar en local |
| `application-cloud.yml` | Despliegue futuro: **todo por variables de entorno** (`${DB_URL}`, `${KAFKA_BROKERS}`…), sin ningún valor hardcodeado | Existe desde ya aunque no haya cloud: obliga a no asumir "solo habrá un entorno" |

- Activación: `spring.profiles.default: local` en `application.yml` — arrancar sin argumentos
  funciona en local; en cloud se activará con `SPRING_PROFILES_ACTIVE=cloud`.
- Si un valor está duplicado entre `local` y `cloud`, pertenece a `application.yml`.
- Ver el porqué (aplazamiento consciente de K8s/entornos) en [design-drivers.md](design-drivers.md#aplazado-no-ahora--sí-más-adelante-cuando-el-sistema-lo-pida).

## Logging (unificado en los 7 servicios)

- **Logback en los 7** (el default de Boot: sin exclusiones ni starters extra) con un
  `logback-spring.xml` **idéntico** en cada `src/main/resources` (el nombre de app sale
  de `springProperty`; niveles por paquete en `application.yml`, nunca en el xml).
  Se descartó unificar sobre Log4j2 (lo usaba solo catalog): exigía cirugía de exclusiones
  en cada parent y es terreno experimental para la imagen nativa GraalVM de user-ms.
- **Patrón**: `fecha nivel logger [app,traceId,spanId,x-external-request-id,userId:...]: msg`.
  traceId/spanId los puebla Micrometer Tracing. `x-user-id` y `x-external-request-id`
  llegan como cabeceras y las vuelca al MDC **Micrometer Baggage**
  (`management.tracing.baggage.remote-fields` + `correlation.fields` en cada
  `application.yml`) — **cero filtros en los micros**.
- **El userId lo escribe solo el gateway** (`UserIdPropagationFilter`): lo saca del JWT
  que él mismo valida (`sub` = UUID, sin PII) y lo manda como cabecera `x-user-id`,
  **pisando siempre la entrante** — el cliente no elige su identidad. **Desde la fase 6
  la cabecera es SOLO trazabilidad**: los micros derivan la identidad del `sub` de su
  propia validación JWT (`arqui-security-starter`) y la ignoran como fuente de verdad.
  Trade-offs aceptados: (1) tráfico directo a un micro sin gateway → userId vacío en
  logs, y una cabecera `x-user-id` inyectada directamente contra el micro entra en sus
  logs (solo en logs: la identidad ya no puede falsificarse así); (2) baggage no sanea:
  `x-external-request-id` entra crudo en el MDC.
- En el gateway `userId` sale vacío en sus propios logs (WebFlux); el traceId une sus
  líneas con las del micro, que sí lo lleva. Detalle en
  [architecture.md](architecture.md#trazabilidad-estado-real).

### Qué se loguea y a qué nivel

| Nivel | Criterio | Dónde vive |
|---|---|---|
| **INFO** | **Hito de negocio**: una línea por hecho funcional relevante, con IDs de negocio (orderId, eventId, sku, código de cupón…). Legible por soporte/PO. | use cases (**application**) y pasos del pipeline de eventos (outbox guardado/publicado, evento consumido/procesado) |
| **DEBUG** | **Cómo técnico**: ramas internas, decisiones, datos no sensibles. Solo visible en local. | adapters (**infrastructure**) |
| **WARN** | **Anomalía técnica recuperable / degradación**: evento a DLQ, retry, conflicto optimista reintentado. | adapters |
| **ERROR** | Requiere intervención; **siempre** con la excepción como último argumento (`log.error("msg", e)`). | exception handlers / adapters |

Reglas adicionales:
- **El MDC ya lleva traza**: el patrón `[app,traceId,spanId,...]` imprime el traceId automáticamente. El **mensaje** lleva IDs de **negocio**, nunca el traceId otra vez.
- **Sin PII en los logs** (misma regla que "sin PII en el bus"): ni emails, ni direcciones, ni payloads volcados. IDs y magnitudes ("3 líneas, total 42.50 EUR"), no dumps.
- **No loguear lo que el framework ya sabe**: para SQL de forma puntual, activa `org.springframework.jdbc.core: DEBUG` en `application-local.yml`; no escribas "ejecutando query…" a mano.
- **El módulo `domain` jamás tiene logger**: es código puro, sin dependencias (ni slf4j). Guardarraíl: regla ArchUnit en los micros con suite (ver abajo).
- **El gateway tiene cero logs de negocio** (cero lógica; el traceId une los saltos).
- **Un rechazo de negocio esperado** (cupón caducado, stock insuficiente, 404) NO es WARN: es INFO como mucho. El sistema diciendo "no" correctamente no es una anomalía.
- **JSON estructurado en consola: NO, nunca** (decisión cerrada 2026-07-12, supersede el "aplazado hasta que exista aggregador" que decía esta línea). Ya hay aggregador — Loki, en el contenedor `lgtm` del compose — pero **los logs viajan a él por OTLP** (appender OTel), ya estructurados y con `trace_id` como metadato. La consola se queda como está, para humanos. Es decir: el disparador se cumplió y la respuesta fue que `logging.structured.format` no hace falta. Ver [observability.md](observability.md).

### Cambio de nivel en caliente (sin redeploy)

El endpoint `loggers` de Actuator permite bajar un micro a DEBUG en ejecución y restaurarlo,
sin redeploy ni reinicio. Requisito: `loggers` incluido en `management.endpoints.web.exposure.include`
(ya configurado en los 4 micros Boot 4 nuevos).

```bash
# Bajar order-ms a DEBUG
curl -X POST http://localhost:8084/actuator/loggers/com.arqui.order \
  -H 'Content-Type: application/json' -d '{"configuredLevel":"DEBUG"}'

# Restaurar a INFO (hereda del application.yml)
curl -X POST http://localhost:8084/actuator/loggers/com.arqui.order \
  -H 'Content-Type: application/json' -d '{"configuredLevel":null}'

# Consultar nivel actual
curl http://localhost:8084/actuator/loggers/com.arqui.order
```

Puertos de referencia: gateway :8080, user-ms :8081, notification-ms :8082,
order-ms :8084, product-ms :8085.

## Otras convenciones transversales

- **Virtual Threads activados en los 6 micros** (`spring.threads.virtual.enabled: true`):
  servicios I/O-bound con modelo imperativo, sin WebFlux. **Excepción documentada**: el
  gateway (operativo desde fase 1) usa Spring Cloud Gateway clásico (reactivo) — decisión y
  porqué en [architecture.md](architecture.md#reparto-de-responsabilidades).
- **Liquibase** en los 6 micros para migraciones → política y comandos en [liquibase.md](liquibase.md).
- **Kafka**: Outbox + relay (nunca `KafkaTemplate` directo) para eventos que reconcilian
  estado de BD; serialización manual con `JsonMapper` (Jackson 3) contra JSON Schema, no
  deserializer automático → criterio completo en [messaging-patterns.md](messaging-patterns.md).
- **Database-per-service**: ver [architecture.md](architecture.md#persistencia).
- **Persistencia**: los micros legacy (user-ms, catalog-ms) usan JPA; **los nuevos usan
  Spring Data JDBC** (decisión 2026-07-06, empezando por product-ms) — persistencia orientada
  al agregado, sin proxies ni lazy-loading entre agregados. No mezcles JPA y JDBC dentro de un
  mismo micro. Bajar a SQL a mano (`JdbcClient` / `NamedParameterJdbcTemplate`) es legítimo en
  tres casos y solo tres → **tabla por micro y criterio completo** en
  [architecture.md § Persistencia](architecture.md#persistencia).
- **Optimistic locking (`@Version`) correcto**: la versión de concurrencia viaja CON el
  agregado (se carga en `reconstitute`, nunca se relee de BD antes de guardar) y se sincroniza
  tras `save`. Releerla de BD en el adapter anula la detección de conflictos — bug real cazado
  y corregido en order-ms (2026-07-08); aplica a cualquier adapter JDBC nuevo del monorepo.
  Cuando la contención **es la norma** (stock en campaña, cupón de campaña), el optimista no
  es la herramienta: se usa `SELECT … FOR UPDATE`, que **exige transacción activa** para valer
  de algo → **qué hace cada micro** en
  [architecture.md § Optimistic locking por micro](architecture.md#optimistic-locking-por-micro).
- **Lombok**: catalog-ms, user-ms y notification-ms lo usan. product-ms lo incorporó el
  2026-07-14 (revierte la decisión 2026-07-06 de "sin Lombok") — uso acotado a `@Slf4j` en
  la capa de aplicación, records siguen siendo el patrón para Value Objects. order-ms sigue
  sin Lombok; no lo introduzcas ahí sin la misma revisión.
- Frontend oficial: `arqui-web/` (npm workspaces, React 19); su stack y estructura interna
  viven en su propio [AGENTS.md](../arqui-web/AGENTS.md), no aquí.
- **Diagramas en Mermaid, no ASCII** (bloques ` ```mermaid `): se renderizan en GitHub, VS
  Code e IDEs, y se revisan en diff como texto. Dos reglas que evitan el `Parse error` que
  solo se ve al abrir el fichero: **entrecomilla las etiquetas de flecha** que lleven
  paréntesis o corchetes (`A -->|"REST + JWT (pendiente)"| B`, porque `(` suelto arranca una
  forma de nodo) y **parte el texto de los nodos con `<br/>`**, nunca con un salto de línea
  literal. Antes de commitear un `.md` con diagramas:

  ```bash
  python3 scripts/check-mermaid.py        # 0 = correcto · 1 = hay algo que corregir
  ```

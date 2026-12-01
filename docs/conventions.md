# Convenciones comunes — Monorepo `arqui`

Reglas que aplican a **todos** los proyectos. Un hecho, una fuente: los micros enlazan aquí,
no copian. Si un micro se desvía, su `docs/decisions.md` debe decir por qué.

## Heterogeneidad de stack (deliberada)

| Micro | Java | Spring Boot | Por qué |
|---|---|---|---|
| arqui-user-ms | 21 | 3.5.x | línea conservadora/LTS: referencia de lo que corre hoy en producción corporativa |
| arqui-catalog-ms | 25 | 4.0.x | línea adelantada: valida la convivencia de Boot 4 en el mismo producto (**no incluido en el repo**: proyecto de terceros, solo local) |
| arqui-notification-ms | 25 | 4.0.x | ídem catalog |
| arqui-product-ms | 25 | 4.1.x | primer micro nuevo de la tienda: valida Boot 4.1 en convivencia con el 4.0.x de catalog/notification |
| arqui-order-ms | 25 | 4.1.x | segundo micro nuevo: mismo Boot 4.1 que product-ms, dominio más rico del monorepo |
| arqui-billing-ms | 25 | 4.1.x | tercer micro nuevo (fase 4): consumidor puro de `OrderPaid`, agregado insert-only |

Esto es un monorepo de referencia: la convivencia de versiones es **intencional** (probar
migraciones y coexistencia), no deuda. `start-all.sh` gestiona los dos JAVA_HOME (los micros
Boot 4.x comparten JDK 25 aunque difieran en versión de Boot).

## Arquitectura hexagonal multi-módulo (los 6 micros)

**Fuente única: [hexagonal-microservices-conventions.md](hexagonal-microservices-conventions.md).**
Ahí vive todo lo hexagonal y no se duplica aquí: estructura canónica de módulos, dónde van los
contratos, por qué los ports están en `application`, naming exhaustivo de puertos y adaptadores,
composition root y frontera transaccional, identidad del agregado, validación por frontera, traducción
de errores, gRPC y qué micro cumple la convención y cuál no.

Lo mínimo para orientarse:

```
arqui-<micro>/
├── *-domain/          ← Java PURO, cero framework
├── *-application/     ← ports (in/out) + casos de uso; depende solo de domain
├── *-infrastructure/  ← POM agregador con UN SUBMÓDULO POR ADAPTER
└── *-bootstrap/       ← único JAR ejecutable
```

| Busco… | Sección |
|---|---|
| Estructura de módulos y submódulos de infraestructura | [§3](hexagonal-microservices-conventions.md#3-estructura-de-referencia-completa) |
| Por qué los ports van en `application` y no en `domain` | [§4.1](hexagonal-microservices-conventions.md#41-por-qué-los-puertos-viven-en-application) |
| Naming (`XxxUseCase`, `XxxRepository`, `JdbcXxxRepository`…) | [§5](hexagonal-microservices-conventions.md#5-convenciones-de-nombres) |
| Composition root: `@Bean` + `ProxyFactory` transaccional | [§10](hexagonal-microservices-conventions.md#10-transacciones-seguridad-y-observabilidad) |
| Identidad del agregado (UUIDv7, RFC 9562, generada en el dominio) | [§9.1](hexagonal-microservices-conventions.md#91-identificadores-uuid-v7-generado-en-el-dominio) |
| Qué micros la cumplen y con qué desviaciones | [§0](hexagonal-microservices-conventions.md#0-alcance-a-qué-micros-aplica-hoy) |

## Coordenadas Maven y raíces de paquete

**Convención vigente (decisión 2026-08-12, D-13, aplicada a los 7 módulos propios).** El
`groupId` es el reverse-DNS del dominio de la organización (`ugarrio.es`) más el producto
(`arqui`), y es **el mismo para todos los micros**:

| Coordenada | Regla | Ejemplo |
|---|---|---|
| `groupId` | `es.ugarrio.arqui` — plano, idéntico en todos los módulos del monorepo | `es.ugarrio.arqui` |
| `artifactId` | `arqui-<contexto>-ms` (sufijo `-ms` ya consolidado; los módulos internos heredan el prefijo) | `arqui-order-ms` |
| `<name>` | Prosa legible, no una copia del `artifactId` | `Arqui Order Service` |
| **paquete Java** | `es.ugarrio.arqui.<contexto>` — **sí lleva el contexto**, aunque el `groupId` no | `es.ugarrio.arqui.order.domain` |

> **`groupId` plano pero paquete con contexto — no es una incoherencia, es deliberado.** El
> `groupId` identifica *quién publica* (una sola organización, un solo repo de artefactos, sin
> ACLs por dominio: no hay nada que separar). El paquete identifica *dónde vive el código*, y ahí
> los 6 micros **no pueden compartir namespace** o colisionan. Deriva el paquete de esta tabla,
> nunca del `groupId`.

**Por qué `groupId` único y no `es.ugarrio.arqui.<contexto>`:** un `groupId` por bounded context
solo se gana cuando Nexus/Artifactory concede permisos de publicación por `groupId` a equipos
distintos. Un equipo y un monorepo → coste sin retorno.

**Por qué se mantiene `-ms` y no se migra a `-service`:** ambos son igualmente estándar, la
diferencia es estética, y `-ms` ya es consistente en los 6 micros y aparece ~1000 veces en
`docker-compose.yml`, `start-all.sh`, los `application.yml`, `.claude/settings.json` y toda la
carpeta `docs/`. Renombrar rompe esos enlaces sin cambiar nada del sistema.

### Estado por microservicio (vigente desde el 2026-08-12 — D-13 cerrada)

`artifactId` no cambió — ya era consistente en los 6 antes de D-13. Lo que cambió es `groupId`
(pasa a ser plano e igual en todos), `<name>` (prosa legible, visible también en el banner de
arranque de cada micro — `src/main/resources/banner.txt`) y el paquete Java (mismo valor que el
`groupId`, con el contexto añadido para que los 6 no colisionen en el mismo namespace):

| Microservicio | `groupId` | `artifactId` | `<name>` | Paquete base |
|---|---|---|---|---|
| Usuarios | `es.ugarrio.arqui` | `arqui-user-ms` | Arqui User Service | `es.ugarrio.arqui.user` |
| Notificaciones | `es.ugarrio.arqui` | `arqui-notification-ms` | Arqui Notification Service | `es.ugarrio.arqui.notification` |
| Pedidos | `es.ugarrio.arqui` | `arqui-order-ms` | Arqui Order Service | `es.ugarrio.arqui.order` |
| Producto | `es.ugarrio.arqui` | `arqui-product-ms` | Arqui Product Service | `es.ugarrio.arqui.product` |
| Facturación | `es.ugarrio.arqui` | `arqui-billing-ms` | Arqui Billing Service | `es.ugarrio.arqui.billing` |
| Gateway | `es.ugarrio.arqui` | `arqui-gateway` | Arqui API Gateway | `es.ugarrio.arqui.gateway` |
| Plataforma (BOM + starters) | `es.ugarrio.arqui` | `arqui-platform` | Arqui Platform | `es.ugarrio.arqui.platform` |

**Catálogo queda fuera de esta tabla, no solo de la migración**: `io.github.icesoft` /
`catalog-service` / `io.github.icesoft.catalog` es un microservicio **externo** que no
mantenemos ([D-6](technical-debt.md#d-6--catalog-ms-fuera-de-la-plataforma-común)) — no se
toca ni su `groupId` ni su paquete, y no cuenta como excepción a esta convención.

**Para un micro nuevo:** copia la fila del que más se parezca (mismo `groupId` plano, paquete
`es.ugarrio.arqui.<contexto-nuevo>`, `artifactId` `arqui-<contexto-nuevo>-ms`) y añade una fila
aquí. No hace falta ninguna otra decisión — la convención ya está cerrada.

## API-first

1. Primero el contrato: `<micro>-api.yaml` (REST) o `.proto` (gRPC).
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

| Nivel | Criterio | Dónde vive | Local/DEV | PROD (`cloud`) |
|---|---|---|---|---|
| **DEBUG/TRACE** | **Cómo técnico**: ramas internas, decisiones, datos no sensibles, parámetros de método, SQL puntual. | adapters (**infrastructure**) | Habilitado — es el nivel por defecto de `com.<raíz-del-micro>` | Deshabilitado — salvo diagnóstico temporal en caliente (ver abajo) |
| **INFO** | **Hito de negocio**: una línea por hecho funcional relevante, con IDs de negocio (orderId, eventId, sku, código de cupón…). Legible por soporte/PO. | use cases (**application**) y pasos del pipeline de eventos (outbox guardado/publicado, evento consumido/procesado) | Habilitado | Habilitado — es el nivel por defecto en `cloud`; con moderación: hitos, nunca por-request |
| **WARN** | **Anomalía técnica recuperable / degradación**: evento a DLQ, retry, conflicto optimista reintentado. | adapters | Habilitado | Habilitado |
| **ERROR** | Requiere intervención; **siempre** con la excepción como último argumento (`log.error("msg", e)`). | exception handlers / adapters | Habilitado | Habilitado — dispara alerta |

**En local, `com.<raíz-del-micro>` va a DEBUG por defecto** en cada `application-local.yml`
(así en los 6 servicios); en `cloud` el default es INFO. No es una elección por micro: es la
regla, y cada `application-local.yml`/`application-cloud.yml` solo la aplica.

**El mecanismo es Lombok `@Slf4j`** en `application` e `infrastructure` (decisión 2026-08-10,
unifica los 5 micros propios): genera exactamente `private static final Logger log =
LoggerFactory.getLogger(Clase.class)` en compile-time — el criterio de qué y cuándo loguear
de esta tabla no cambia por usar la anotación en vez de escribirlo a mano. `bootstrap` puede
usarla igual si necesita loguear (hoy no lo hace en ningún micro).

Reglas adicionales:
- **El MDC ya lleva traza**: el patrón `[app,traceId,spanId,...]` imprime el traceId automáticamente. El **mensaje** lleva IDs de **negocio**, nunca el traceId otra vez.
- **Sin PII en los logs** (misma regla que "sin PII en el bus"): ni emails, ni direcciones, ni payloads volcados. IDs y magnitudes ("3 líneas, total 42.50 EUR"), no dumps.
- **No loguear lo que el framework ya sabe**: para SQL de forma puntual, activa `org.springframework.jdbc.core: DEBUG` en `application-local.yml`; no escribas "ejecutando query…" a mano.
- **El módulo `domain` jamás tiene logger, con o sin Lombok**: es código puro, sin dependencias (ni slf4j, ni ninguna anotación de Lombok). Guardarraíl: `domainIsPureJava` + `domainHasNoLogger` en ArchUnit (ver abajo) — ninguna de las dos reglas admite `lombok`/`lombok..` en el dominio, a diferencia de `application`.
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
  mismo micro. Bajar a SQL a mano es legítimo en tres casos y solo tres → **tabla por micro y
  criterio completo** en [architecture.md § Persistencia](architecture.md#persistencia);
  comparativa JPA / Spring Data JDBC / Spring JDBC y cómo se aísla en el adaptador, en
  [§9](hexagonal-microservices-conventions.md#9-persistencia-selección-de-tecnología).
- **`JdbcClient` preferente para SQL a mano** (decisión 2026-08-11, cierra D-9): API moderna
  y más legible que `NamedParameterJdbcTemplate` para el caso común (una fila, un
  `query`/`update`). **Excepción explícita: escritura por lotes.**
  `JdbcClient.StatementSpec` no tiene `batchUpdate` (verificado contra `spring-jdbc` 7.0.8) —
  un adapter que escribe N filas en una sola sentencia (`stock_movement`, upsert de
  `stock_reservation`) se queda en `NamedParameterJdbcTemplate.batchUpdate`, no se fuerza a
  JdbcClient a costa de convertir un batch en N round-trips. Nombra la excepción en vez de
  dejarla implícita: es la única razón legítima para no usar JdbcClient en un adapter nuevo.
- **Optimistic locking (`@Version`) correcto**: la versión de concurrencia viaja CON el
  agregado (se carga en `reconstitute`, nunca se relee de BD antes de guardar) y se sincroniza
  tras `save`. Releerla de BD en el adapter anula la detección de conflictos — bug real cazado
  y corregido en order-ms (2026-07-08); aplica a cualquier adapter JDBC nuevo del monorepo.
  Cuando la contención **es la norma** (stock en campaña, cupón de campaña), el optimista no
  es la herramienta: se usa `SELECT … FOR UPDATE`, que **exige transacción activa** para valer
  de algo → **qué hace cada micro** en
  [architecture.md § Optimistic locking por micro](architecture.md#optimistic-locking-por-micro).
- **Lombok**: uso acotado a `@Slf4j` en `application`/`infrastructure`, en los 5 micros propios
  (decisión 2026-08-10, unifica product-ms, order-ms y billing-ms con user-ms y
  notification-ms, que ya lo usaban; billing-ms no tenía Lombok en ningún `pom.xml` y lo
  incorpora igual que product-ms/order-ms). `domain` nunca lleva Lombok — ni `@Slf4j` ni
  ninguna otra anotación —, y la garantía es estructural, no solo de ArchUnit: Lombok se
  declara en `dependencyManagement` de cada pom raíz, no en las dependencias comunes que
  hereda todo módulo, así que un `domain` que no la declara explícitamente no la tiene en su
  classpath (`domainIsPureJava` en ArchUnit es el segundo guardarraíl, para product-ms,
  order-ms y billing-ms). Los Value Objects del dominio siguen siendo records, nunca
  `@Value`/`@Data` de Lombok — eso sería justo la anotación que la regla anterior prohíbe.
  catalog-ms (fuera de esta convención) usa Lombok más allá de `@Slf4j`; no es plantilla.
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

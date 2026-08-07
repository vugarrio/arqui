---
description: Buenas prácticas y notas de Spring Boot 4 recopiladas de fuentes externas (oficiales y de terceros). Documento de referencia, NO alineado con este repo.
---

# Spring Boot 4 — Buenas prácticas y notas (referencia externa)

> **Qué es este documento y qué no.** Es un volcado ordenado de lo que dicen las **fuentes
> externas** sobre Spring Boot 4: release notes oficiales, guía de migración, documentación de
> referencia y artículos del equipo de Spring. **No describe este monorepo ni sus decisiones.**
> Está escrito así a propósito: sirve como vara de medir independiente para después auditar qué
> se aplica aquí y qué no. Si una recomendación de este documento contradice algo del repo, este
> documento no gana automáticamente — pero la diferencia debe ser una decisión consciente.
>
> Fuentes al final. Fecha de recopilación: **2026-08-07**, versión de referencia **4.1.0**.

---

## 1. Ficha técnica: requisitos y línea base

| Requisito | Spring Boot 4.1 |
|---|---|
| Java | **mínimo 17**, compatible hasta **26**. La doc recomienda usar el último LTS |
| Spring Framework | **7.0.8** o superior |
| Maven | 3.6.3+ |
| Gradle | 8.14+ (línea 8.x) o 9.x |
| Servlet | **6.1** — Tomcat 11.0.x, Jetty 12.1.x |
| GraalVM | Community **25**+, Native Build Tools 1.1.1 |
| Kotlin | 2.2+ |

Dos matices que se prestan a confusión: **el mínimo es Java 17, no 21** (varios artículos
divulgativos dicen 21; la doc oficial de requisitos dice 17), y **Undertow ya no está
soportado** — se eliminó por incompatibilidad con Servlet 6.1. Quien lo use debe migrar a
Tomcat o Jetty antes de subir.

## 2. El cambio estructural: Boot 4 es modular

Es la diferencia más profunda con la línea 3.x y la que más trabajo da al migrar.

- Los "jars monolíticos" se rompen en módulos con el patrón **`spring-boot-<tecnología>`**, y el
  paquete raíz pasa a ser **`org.springframework.boot.<tecnología>`**. Ejemplo: el soporte de
  GraphQL vive en `spring-boot-graphql`, paquete `org.springframework.boot.graphql`.
- Los starters siguen el patrón `spring-boot-starter-<tecnología>`, y los de test
  `spring-boot-starter-<tecnología>-test`.
- **Consecuencia práctica:** quien declaraba dependencias directas sin starter (por ejemplo
  Flyway o Liquibase a pelo) ahora necesita el starter correspondiente
  (`spring-boot-starter-flyway`, `spring-boot-starter-liquibase`) para que la auto-configuración
  se active.

**Recomendación oficial de migración:** añadir temporalmente **`spring-boot-starter-classic`**
para que la aplicación arranque como antes, y después ir sustituyéndolo por los starters
modulares uno a uno. Es un puente, no un destino: dejarlo puesto anula el beneficio de la
modularización (arranque más ligero, menos auto-configuración evaluada).

### Reubicaciones de paquete a vigilar

| Antes | Ahora |
|---|---|
| `BootstrapRegistry` | `org.springframework.boot.bootstrap` |
| `EnvironmentPostProcessor` (`org.springframework.boot.env`) | `org.springframework.boot` |
| `@PropertyMapping` (`...test.autoconfigure.properties`) | `org.springframework.boot.test.context` |

## 3. Jackson 3: el cambio que más código rompe

Boot 4 lleva **Jackson 3** por defecto (Framework 7 soporta 3.x en toda la pila, con repliegue a
2.x). Implicaciones:

- El groupId pasa de `com.fasterxml.jackson` a **`tools.jackson`**. **Excepción:**
  `jackson-annotations` mantiene `com.fasterxml.jackson.core`.
- Renombrados de clases y anotaciones:
  - `JsonObjectSerializer` → `ObjectValueSerializer`
  - `Jackson2ObjectMapperBuilderCustomizer` → `JsonMapperBuilderCustomizer`
  - `@JsonComponent` → **`@JacksonComponent`**
- 4.1 añade *customizers* de factoría: `JsonFactoryBuilderCustomizer`,
  `CborFactoryBuilderCustomizer`, `XmlFactoryBuilderCustomizer`, y restricciones de factoría por
  propiedades `spring.jackson.factory`.

> ⚠️ **Punto a verificar contra la doc de tu versión exacta.** Las *features* de lectura/escritura
> de Jackson se pueden configurar por propiedad, pero las fuentes consultadas no coinciden en el
> prefijo: las release notes de 4.1 citan `spring.jackson.read.*` / `spring.jackson.write.*`,
> mientras la guía de migración indica que quedan bajo `spring.jackson.json.read` /
> `spring.jackson.json.write`. No lo di por cerrado; contrástalo en el apéndice de propiedades de
> la versión concreta antes de escribirlo en un `application.yml`.

## 4. Null-safety con JSpecify

Framework 7 abandona las anotaciones de nulabilidad con semántica **JSR 305** (deprecadas) y
adopta **JSpecify**. La base de código de Spring está migrada y ahora declara la nulabilidad de
**genéricos, arrays y varargs**, cosa que antes no era expresable.

Ventajas que argumenta el equipo de Spring: especificación formal de verdad, dependencia
canónica sin *split packages*, mejor tooling e integración con Kotlin.

**Buena práctica asociada:** combinar JSpecify con **NullAway** en el build para que las
violaciones fallen en compilación y no en producción. Spring publicó una guía específica sobre
este combo.

## 5. Clientes HTTP declarativos (HTTP Service Clients)

Una de las incorporaciones con más impacto en el día a día: interfaces Java anotadas cuya
implementación genera el framework.

```java
@HttpExchange("/users")
public interface UserClient {

    @GetExchange("/{id}")
    User byId(@PathVariable String id);
}
```

Registro con **`@ImportHttpServices`** (paquete `org.springframework.web.service.registry`),
repetible y con soporte de grupos:

```java
@SpringBootApplication
@ImportHttpServices(basePackages = "com.example.clients")
public class MyApplication { }

// o por grupos, para configurarlos por separado
@SpringBootApplication
@ImportHttpServices(group = "echo", types = EchoService.class)
@ImportHttpServices(group = "other", types = OtherService.class)
public class MyApplication { }
```

Configuración: **global** bajo `spring.http.clients`, **por grupo** bajo
`spring.http.serviceclient.<grupo>`. Sin grupo explícito, el cliente cae en el grupo `default`.

```yaml
spring:
  http:
    clients:
      connect-timeout: 2s
      read-timeout: 1s
      redirects: dont-follow
    serviceclient:
      echo:
        base-url: "https://echo.zuplo.io"
        connect-timeout: 2s
        read-timeout: 2s
```

**Recomendaciones que se repiten en las fuentes:** fijar siempre *timeouts* explícitos (los
valores por defecto rara vez son los que quieres en producción), y agrupar por servicio remoto
para poder afinar cada integración por separado. 4.1 añade además manejo de cookies
(`withCookieHandling()` y `spring.http.clients.cookie-handling`) y **mitigación de SSRF** con
`InetAddressFilter`, tanto en el cliente bloqueante como en el reactivo.

## 6. Versionado de API de primera clase

Spring MVC y WebFlux incorporan soporte nativo de **API versioning**: resolución, parseo,
validación y marcado de versiones **obsoletas**, tanto en servidor como en cliente. Boot 4
auto-configura la pieza con propiedades `spring.mvc.apiversion.*` / `spring.webflux.apiversion.*`.

Deja de hacer falta el cableado artesanal (interceptores, prefijos de ruta a mano, cabeceras
parseadas en cada controller) que era lo habitual hasta 3.x.

## 7. Resiliencia en el núcleo (sin Resilience4j para lo básico)

Framework 7 incorpora resiliencia al core:

- **`@Retryable`** — reintentos por método o por jerarquía de clase. **Se adapta solo a métodos
  reactivos**: si el retorno es reactivo, decora la *pipeline* con las capacidades de reintento
  de Reactor.
- **`@ConcurrencyLimit`** — límite de concurrencia por método o por clase.
- **`RetryTemplate`** — soporte programático.
- Se habilitan con **`@EnableResilientMethods`** en una clase `@Configuration`.

**Lectura crítica:** esto no sustituye a Resilience4j en escenarios serios (circuit breaker con
métricas, bulkheads, rate limiting, *fallbacks* elaborados), pero **sí elimina la dependencia
extra para el 80 % de los casos**: "reintenta esta llamada 3 veces" ya no justifica meter una
librería entera.

Atención a los nombres de los atributos, que no son los de `spring-retry`: es **`maxRetries`**
(por defecto `3`, y el total de intentos es `1 + maxRetries`), más `delay` / `jitter` /
`multiplier` / `maxDelay` en **milisegundos**, con variantes `...String` que aceptan formato de
duración (`"5s"`, `"PT5S"`), *placeholders* y SpEL. Filtrado por `includes` / `excludes` /
`predicate`.

> ⚠️ **Gotcha de proxy: `@Retryable` en una implementación + proxy JDK = anotación muerta.** Es
> AOP por proxy. Si el bean implementa una interfaz, el proxy por defecto es JDK dinámico
> **basado en la interfaz**, y una `@Retryable` declarada en el método de la *implementación*
> **no se aplica**: no reintenta, no avisa, no falla. El bean sigue siendo un proxy, así que
> comprobar "¿es proxy?" no detecta el problema.
>
> Salidas, en orden de preferencia según la documentación: anotar la clase afectada con
> **`@Proxyable(ProxyType.TARGET_CLASS)`** (`org.springframework.context.annotation`) para pedir
> CGLIB solo en ese bean; o `@EnableResilientMethods(proxyTargetClass = true)` para forzarlo en
> global, que la propia doc desaconseja frente a lo anterior. Poner la anotación en la interfaz
> también funciona, pero mete el framework en el contrato.
>
> **Corolario:** cualquier anotación de este tipo merece un test que cuente los intentos reales.
> Sin él no hay forma de distinguir "reintenta" de "parece que reintenta".

## 8. Observabilidad

- Métricas y trazas van por **Micrometer Observation**; los tres pilares son logs, métricas y
  trazas.
- Boot 4 trae **`spring-boot-starter-opentelemetry`**: exportación de métricas y trazas por OTLP
  con configuración automática del SDK. Es la vía recomendada frente a ensamblar exportador,
  registro y *bridge* a mano.
- El módulo actuator expone un bean `OpenTelemetry` y registra automáticamente
  `SdkTracerProvider`, `ContextPropagators`, `SdkLoggerProvider` y `SdkMeterProvider`. Los
  atributos del `Resource` se configuran con **`management.opentelemetry.resource-attributes`**.
- 4.1 añade **`management.opentelemetry.enabled`** (apagar el SDK por completo) y
  **`management.opentelemetry.tracing.sampler`** (configurar el muestreo).
- Anotaciones `@Observed`, `@Timed`, `@Counted`, `@MeterTag`, `@NewSpan`: requieren activar
  **`management.observations.annotations.enabled=true`** y añadir `org.aspectj:aspectjweaver`.
  No van solas.
- Para no reportar todo: propiedades `management.observations.enable`, o beans
  **`ObservationPredicate`** para control fino (la observación se reporta solo si todos devuelven
  `true`).
- 4.1 mejora la propagación de contexto a métodos **`@Async`** y auto-configura convenciones de
  observación para **Kafka y RabbitMQ**.

> ⚠️ **`@Async` NO propaga el contexto solo — hay que activarlo.** Las release notes se leen como
> si fuera automático; la documentación de referencia es explícita en que no lo es:
> *"If you're working with `@Async` methods and the `AsyncTaskExecutor` is auto-configured, you
> have to opt-in for context propagation using the `spring.task.execution.propagate-context`
> property"*. Y si eres tú quien configura el `AsyncTaskExecutor`, entonces tienes que registrar
> un bean **`ContextPropagatingTaskDecorator`** a mano. Sin una de las dos cosas, **todo trabajo
> que salte a otro hilo pierde traceId y spanId**: los logs de ese tramo salen sin correlación y
> el span no se enlaza con la traza padre. Es un fallo silencioso — nada peta, simplemente la
> traza aparece cortada.
>
> Coste a tener en cuenta: el decorador añade sobrecarga por tarea y la propia doc desaconseja
> usarlo en aplicaciones que ejecutan muchísimas tareas muy pequeñas.

**Buena práctica transversal:** en producción, muestrear (no trazar el 100 %) y no exponer el
actuator entero. Exponer solo lo necesario:

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
      base-path: /actuator
  endpoint:
    health:
      show-details: when_authorized   # nunca 'always' abierto en producción
      show-components: always
```

`show-details: always` sin autenticación filtra topología interna (BD, brokers, dependencias).
Es un fallo de seguridad frecuente y barato de evitar.

## 9. Configuración: `@ConfigurationProperties` sobre `@Value`

Recomendación clásica que sigue vigente y que Boot 4 refuerza con el binding a constructor:

- Agrupa la configuración en tipos inmutables (`record` o clase con constructor) anotados con
  `@ConfigurationProperties`, en lugar de sembrar `@Value` por todo el código.
- Ventajas: validación con Bean Validation, metadatos para el IDE, tipado y testabilidad. Un
  `@Value("${...}")` mal escrito falla en runtime; un binding tipado falla al arrancar.
- **Novedad 4.1:** `spring.config.import` admite **codificación explícita**, con sintaxis
  `classpath:import.properties[encoding=utf-8]`.

## 10. Datos

- **`spring.datasource.connection-fetch`** (4.1) con valores `eager` / `lazy`: en `lazy` envuelve
  el `DataSource` en `LazyConnectionDataSourceProxy` y **no abre conexión hasta que se usa de
  verdad**. Útil en endpoints transaccionales que a menudo no tocan la BD.
- **Modos de arranque de Spring Data JPA afinados en 4.1**: el modo `deferred` ahora **exige** un
  bean `AsyncTaskExecutor`, y `lazy` ya no fija el *bootstrap executor*.
- Propiedades de MongoDB reorganizadas: `spring.data.mongodb.*` → **`spring.mongodb.*`** para
  las de conexión, y `management.health.mongo.*` → `management.health.mongodb.*`.
- Spring Session: `spring.session.redis` → **`spring.session.data.redis`**.
- **`@RedisListener`** (4.1): registra automáticamente el `RedisMessageListenerContainer`, con
  opciones bajo `spring.data.redis.listener.*`.

## 11. Testing

- Starter recomendado: **`spring-boot-starter-test`** (arrastra JUnit Jupiter, AssertJ,
  Hamcrest y compañía) sobre `spring-boot-test` + `spring-boot-test-autoconfigure`.
- **Usa *test slices*** antes que `@SpringBootTest` completo. Levantar todo el contexto para
  probar un controller es el error de rendimiento más común en suites Spring.
- **`@MockBean` y `@SpyBean` están sustituidos** por **`@MockitoBean`** y **`@MockitoSpyBean`**.
  Migración obligatoria al subir.
- **`RestTestClient`**: cliente de test nuevo, válido tanto en modo mock como en test de
  integración real.
- `TestRestTemplate` ahora **requiere `@AutoConfigureTestRestTemplate`**; ya no aparece solo.
- **Testcontainers** con **`@ServiceConnection`**: conecta el contenedor con la configuración de
  la aplicación sin escribir propiedades a mano. Es preferible a `@DynamicPropertySource`, que
  queda para lo que `@ServiceConnection` no cubre. 4.1 añade `@ServiceConnection` para RabbitMQ
  Streams (`type = RabbitStreamConnectionDetails.class`).
- **Ojo en Maven**: desde 4.1, `-DskipTests` **ya no** salta el procesado AOT de tests; el plugin
  solo reacciona a **`maven.test.skip`**. Es una fuente silenciosa de builds lentos o rotos.

## 12. Novedades específicas de 4.1

- **gRPC de primera clase**: servidor y cliente, con servidor autónomo sobre Netty o integración
  Servlet para exponer gRPC sobre HTTP/2.
- **Log4j**: rotación de ficheros con cuatro estrategias — tamaño (por defecto), tiempo,
  tamaño-y-tiempo, y cron.
- **OAuth2 Resource Server**: extracción de *authorities* del JWT mediante expresiones SpEL con
  **`spring.security.oauth2.resourceserver.jwt.authorities-claim-expressions`**. Evita escribir
  un converter propio para los casos habituales.
- **Endpoint `info`** enriquecido: `process.uptime`, `process.startTime`, `process.currentTime`,
  `process.timezone`, `process.locale`, `process.workingDirectory`.
- **RabbitMQ Streams con SSL**: `spring.rabbitmq.stream.ssl.enabled` y
  `spring.rabbitmq.stream.ssl.bundle`.
- **LDAP embebido con SSL**: `spring.ldap.embedded.ssl.bundle`.
- **Spring Batch sobre MongoDB**: starter `spring-boot-batch-data-mongo`, inicialización de
  esquema con `spring.batch.data.mongo.schema.initialize`.

## 13. Qué se ha eliminado (revisar antes de migrar)

**Framework 7:** `spring-jcl`, soporte de `javax.annotation` / `javax.inject`, `ListenableFuture`,
soporte de `Theme`, opciones de *path mapping*, OkHttp3, Undertow.

**Boot 4.0:** Undertow, auto-configuración de Pulsar Reactive, *launch scripts* ejecutables
embebidos, soporte directo de Spring Session sobre Hazelcast y MongoDB, integración con Spock
(incompatibilidad con Groovy 5).

**Boot 4.1:** todo lo que quedó deprecado en 4.0 **se ha eliminado** — compila sin *warnings* de
deprecación antes de subir. Además: se retira el modo jar `layertools` (usar `tools`), y Apache
Derby queda deprecado tras la retirada del proyecto (migrar a H2 o HSQL).

**Deprecados en 4.1:** `DatabaseDriver.DERBY`, `EmbeddedDatabaseConnection.DERBY`, la
configuración de la API V1 de Dynatrace (usar V2) y **LiveReload en Devtools (sin reemplazo)**.

## 14. Checklist de migración 3.x → 4.x

Orden sugerido por las fuentes oficiales:

1. **Antes de tocar nada**: subir a la última 3.5.x y eliminar todo uso de API deprecada.
2. Verificar línea base: Java 17+ (mejor el último LTS), Maven/Gradle en versión mínima,
   contenedor Servlet 6.1 (fuera Undertow).
3. Añadir `spring-boot-starter-classic` como red de seguridad para el primer arranque.
4. **Jackson 3**: reemplazar imports `com.fasterxml.jackson` por `tools.jackson` (salvo
   `jackson-annotations`), y renombrar `@JsonComponent` → `@JacksonComponent`,
   `Jackson2ObjectMapperBuilderCustomizer` → `JsonMapperBuilderCustomizer`.
5. Sustituir starters implícitos por los modulares (`spring-boot-starter-flyway`,
   `-liquibase`, etc.) y quitar `starter-classic`.
6. Revisar propiedades renombradas (MongoDB, Spring Session, health de Mongo).
7. **Tests**: `@MockBean`/`@SpyBean` → `@MockitoBean`/`@MockitoSpyBean`; añadir
   `@AutoConfigureTestRestTemplate` donde uses `TestRestTemplate`.
8. Reubicaciones de paquete (`BootstrapRegistry`, `EnvironmentPostProcessor`, `@PropertyMapping`).
9. Si vas a 4.1: cambiar `-DskipTests` por `maven.test.skip` en los scripts de build.
10. Solo cuando compile y los tests pasen: adoptar lo nuevo (HTTP Service Clients, API
    versioning, `@Retryable`, starter de OpenTelemetry).

## 15. Buenas prácticas generales que las fuentes repiten

No son de Boot 4 en particular, pero aparecen sistemáticamente en las guías de producción:

- **Diseñar para el fallo desde el día uno**: *timeouts*, reintentos con *backoff*, circuit
  breaker y límites de concurrencia. No añadirlos cuando ya duele.
- **Observabilidad desde el día uno**, no como fase posterior: las tres señales correlacionadas
  por *traceId*.
- **Exposición mínima del actuator** y `health` con detalle solo para usuarios autorizados.
- **Configuración externalizada y tipada**; nada de secretos en el `application.yml` versionado.
- **GraalVM native / AOT** cuando el arranque en frío importe (escalado agresivo, *serverless*);
  no como decisión por defecto: complica el build y limita la reflexión dinámica.
- **Virtual Threads** para cargas imperativas dominadas por E/S: dan buena parte del beneficio de
  la programación reactiva sin su coste de legibilidad. No ayudan en cargas de CPU.

---

## Fuentes

**Oficiales**

- [Spring Boot 4.1 Release Notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.1-Release-Notes)
- [Spring Boot 4.0 Release Notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Release-Notes)
- [Spring Boot 4.0 Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide)
- [Spring Boot — System Requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Spring Boot — REST Clients (HTTP Service Clients)](https://docs.spring.io/spring-boot/reference/io/rest-client.html)
- [Spring Boot — Testing](https://docs.spring.io/spring-boot/reference/testing/index.html)
- [Spring Boot — Observability](https://docs.spring.io/spring-boot/reference/actuator/observability.html)
- [Spring Boot — Production-ready Features](https://docs.spring.io/spring-boot/reference/actuator/index.html)
- [Spring Framework 7.0 Release Notes](https://github.com/spring-projects/spring-framework/wiki/Spring-Framework-7.0-Release-Notes)
- [Spring Framework — Resilience Features](https://docs.spring.io/spring-framework/reference/core/resilience.html)
- [Spring Framework — Null-safety](https://docs.spring.io/spring-framework/reference/7.0/core/null-safety.html)

**Blog de Spring**

- [Core Spring Resilience Features: @ConcurrencyLimit, @Retryable, and RetryTemplate](https://spring.io/blog/2025/09/09/core-spring-resilience-features/)
- [Null Safety in Spring applications with JSpecify and NullAway](https://spring.io/blog/2025/03/10/null-safety-in-spring-apps-with-jspecify-and-null-away/)

**Terceros (calidad desigual, contrastar siempre con lo oficial)**

- [Pro Spring Boot 4 — Springer/Apress](https://link.springer.com/book/10.1007/979-8-8688-2640-5)
- [Spring Boot 4 In Practice — Leanpub](https://leanpub.com/springboot4inpractice)
- [Baeldung — Spring Boot Actuator](https://www.baeldung.com/spring-boot-actuators)

**Sin confirmar en esta recopilación** (no dar por cierto sin verificar):

- Prefijo exacto de las propiedades de *features* de lectura/escritura de Jackson (§3).
- Calendario de soporte OSS/comercial por versión: la página del proyecto remite a un *release
  calendar* que no pude leer.

# Fase 6 — Plataforma de starters: seguridad + observabilidad · Plan de implementación

> **✅ CERRADA Y MERGEADA A MAIN (2026-07-20)** — merge `--no-ff` `8c0e35d`, 26 commits.
> **La fase 6 quedó como SOLO seguridad**: el `arqui-observability-starter` (chunk 4) se
> implementó, se verificó y se DESCARTÓ por decisión del PO (la observabilidad vuelve al
> patrón por-micro de docs/observability.md). Lo entregado: `arqui-platform` (agregador +
> BOM) + `arqui-security-starter` (converter de roles único, chain por defecto retirable,
> `CurrentUser` con la identidad del `sub`), adoptado por notification-ms, order-ms,
> product-ms y billing-ms; gateway documenta `x-user-id` como traza. Verificado E2E vía
> gateway. El chunk 4 y los pasajes sobre observabilidad de abajo quedan como REGISTRO
> HISTÓRICO de lo planeado, no de lo que hay en main.

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** crear la plataforma compartida del monorepo (`arqui-platform/`: padre agregador + BOM)
con dos starters para los micros Boot 4 — `arqui-security-starter` (validación JWT + identidad
tipada `CurrentUser`, cerrando el hallazgo de seguridad de la review de fase 5: adiós
`x-user-id` como fuente de verdad) y `arqui-observability-starter` (deps OTel con la versión
del appender alineada, instalación del appender de logs y defaults seguros, hoy copiados a
mano en cada micro según docs/observability.md).

**Architecture:** `arqui-platform/` es un proyecto Maven agregador con tres módulos: el BOM
(`arqui-platform-bom`, pom importable que fija las versiones de la familia — los micros nunca
fijan versiones de starters sueltas), el starter de seguridad (auto-configuración con
`JwtAuthenticationConverter` único, `SecurityFilterChain` por defecto retirable, `CurrentUser`
+ resolver) y el de observabilidad (deps `spring-boot-starter-opentelemetry` + appender logback
alineado, bean `OpenTelemetryAppender.install`, defaults OFF por `EnvironmentPostProcessor` y
fragmento logback includable). Los micros importan el BOM y declaran los starters sin versión.

**Tech Stack:** Java 25 + Spring Boot 4 (la MISMA versión que los micros — leerla de
`arqui-notification-ms/pom.xml`, no asumirla), `spring-boot-starter-oauth2-resource-server`,
`spring-boot-starter-opentelemetry` + `opentelemetry-logback-appender-1.0:2.28.1-alpha`
(regla appender↔SDK de docs/observability.md), JUnit 5 + `ApplicationContextRunner`.

**Decisiones de alcance (PO, 2026-07-19):**
- Estructura de plataforma: `arqui-platform/` (padre + BOM) — NO starters sueltos en la raíz.
  Un starter = una capacidad; nada de dominio ni utilidades "ya que estamos".
- Solo Boot 4: notification-ms, order-ms, product-ms, billing-ms (+ gateway para el starter de
  observabilidad — es Boot 4 reactivo y ese starter no tiene nada servlet-only). user-ms
  (Boot 3, emisor del token) queda FUERA de ambos hasta su migración.
- Identidad SIEMPRE del `sub` del JWT validado; `x-user-id` deja de ser entrada de controllers
  (notification-ms, product-ms) y queda como traza del gateway.
- `POST /notifications` y `/notifications/bulk` pasan a ROLE_ADMIN; GET/stream/markAsRead
  fuerzan `userId == sub` para ROLE_USER (admin exento en GET).
- catalog-ms: si resulta ser Boot 4, se instrumenta vía el starter de observabilidad (cierra
  el único pendiente del plan LGTM); si no, se documenta y queda fuera.

## Flujo de punta a punta: dónde se valida qué

Una compra que acaba en push web cruza el sistema en dos tramos. En el **síncrono** (el usuario
espera) cada salto valida el MISMO JWT con la clave pública cacheada (~0,1 ms de CPU, sin red:
el JWKS se descarga una vez); la identidad sale siempre del `sub` del token validado — la
cabecera `x-user-id` queda como traza, nunca como fuente de verdad. En el **asíncrono** (el
usuario no espera) no viaja ningún JWT: el userId va en el payload del evento y la confianza es
de infraestructura (broker/red), no de tokens por mensaje. La fase 6 solo toca el tramo
síncrono, y sin añadir validaciones que no existieran ya.

```mermaid
flowchart TD
    ANA["🧑 Ana — web React<br/>abre el stream SSE con Bearer al entrar"]

    subgraph SYNC["TRAMO SÍNCRONO — el usuario espera · JWT validado en cada salto"]
        GW["Gateway :8080<br/>valida firma+exp (JWKS cacheado) ~0,1 ms<br/>token relay: reenvía el MISMO Bearer"]
        OMS["order-ms :8084<br/>starter fase 6: valida JWT ~0,1 ms<br/>CurrentUser.userId = jwt.sub<br/>réplica local: NO llama a product-ms"]
        DB[("Postgres<br/>checkout + outbox<br/>misma tx ~5 ms")]
    end

    subgraph ASYNC["TRAMO ASÍNCRONO — el usuario NO espera · SIN JWT (userId en el payload)"]
        K{{"Kafka<br/>arqui.order.events"}}
        NMS["notification-ms :8082<br/>consumer sin token<br/>persiste ANTES de publicar"]
        R{{"Redis Pub/Sub<br/>web-notifications<br/>broadcast a TODOS los pods"}}
    end

    ANA -->|"1 · POST /api/orders + Bearer JWT"| GW
    GW -->|"2 · mismo Bearer"| OMS
    OMS --> DB
    OMS -->|"3 · 201 en ~20-50 ms — el JWT pesa menos del 1%"| ANA

    OMS -.->|"4 · relay outbox: OrderPaid v2 con userId"| K
    K -.->|"5 · grupo notification-ms"| NMS
    NMS -.->|"6 · PUBLISH userId + eventId + payload"| R
    R -.->|"7 · entrega el pod que tenga la conexión"| NMS
    NMS -.->|"8 · SSE event notification → 🔔 toast<br/>el userId del emitter = sub del token, no x-user-id"| ANA

    classDef persona fill:#EEEDFE,stroke:#534AB7,color:#26215C;
    classDef svc fill:#E1F5EE,stroke:#0F6E56,color:#04342C;
    classDef infra fill:#F1EFE8,stroke:#888780,color:#2C2C2A;
    class ANA persona;
    class GW,OMS,NMS svc;
    class K,R,DB infra;
```

Lectura de eficiencia: los dos únicos puntos que validan JWT ya lo hacían antes de la fase 6
(defensa en profundidad de las fases 2-5). El coste criptográfico (~0,1 ms/salto, CPU pura) es
1-2 órdenes de magnitud menor que cualquier query o salto HTTP del mismo flujo, y el tramo
Kafka→Redis→SSE no cambia ni un byte. La fase 6 cambia la FUENTE de la identidad, no el número
de validaciones.

**Estado de partida verificado (2026-07-19):**
- Claims reales de user-ms (`JwtTokenAdapter`): `sub` = userId (UUID), `email`, `roles` (lista
  CON prefijo `ROLE_`). **No hay claim de nombre** → `CurrentUser` no lleva fullName.
- El `jwtAuthenticationConverter()` privado está copiado carácter a carácter en los 4
  SecurityConfig (claim `roles`, prefijo `""`).
- order-ms ya deriva la identidad del token (`AuthenticatedUser.java`, rest) — patrón a
  generalizar; su SecurityConfig define además matchers por rol y entry points JSON propios.
- notification-ms usa `x-user-id` en `NotificationRestController`; product-ms en
  `ProductController`/`CreateProductCommand` (auditoría createdBy).
- Observabilidad (docs/observability.md, patrón Boot 4 = notification-ms): en CADA micro se
  repiten (1) las deps `spring-boot-starter-opentelemetry` + appender logback con la regla de
  versión appender↔SDK (2.28.1-alpha para Boot 4.1/SDK 1.62 — product-ms arrastra el camino
  viejo 2.21.0-alpha + pin de api-incubator, a retirar), (2) el bean `OtelConfig` con
  `OpenTelemetryAppender.install(...)` (sin él los logs se descartan en silencio), (3) el
  appender `OTEL` de `logback-spring.xml` con `captureMdcAttributes=*`, y (4) los toggles
  OFF-en-común/ON-en-local. Los toggles Kafka (`observation-enabled`) y el sampling son
  por-micro y NO van al starter.
- Los micros son proyectos Maven independientes que se consumen del repo local (`mvn install`):
  `arqui-platform` se instala antes que ellos (actualizar orden en `start-all.sh`/README si lo
  documentan).

**Rama de trabajo:** `claude/fase6-security-starter` (crear desde main al empezar).

**CAMBIO DE ALCANCE (PO, 2026-07-20):** el `arqui-observability-starter` (chunk 4) se
implementó, se verificó en vivo y se DESCARTÓ: la observabilidad vuelve al patrón por-micro
de docs/observability.md (reverts b54e9fd..c07563c + limpieza 40b28d7). La fase 6 queda como
**solo seguridad**: plataforma (BOM + arqui-security-starter) + adopción en los 4 micros +
gateway documentado. Aprendizaje conservado en docs/observability.md: una autoconfig con
`@ConditionalOnBean(OpenTelemetry.class)` debe ordenarse tras `OpenTelemetrySdkAutoConfiguration`
o el install del appender desaparece en silencio. Además, catalog-ms es Boot 4.0.6/SDK 1.55
(incompatible con el appender 2.28.x): la decisión condicional de la Task 16 queda sin efecto.

**Estado final (2026-07-20): CERRADA y MERGEADA (`8c0e35d`).** Tasks 1-12, 17 y 18 completas;
chunk 4 (Tasks 13-16) revertido. E2E verificado vía **gateway :8080** con JWTs reales
(`d610094`):
- stream con `x-user-id: cc000000-…-01` ajeno + Bearer de user → 200 pero el emitter se registró
  con el sub `bbbbbbbb-…` (la cabecera solo queda como traza MDC).
- `POST /api/notifications` con ROLE_USER → 403 `ACCESS_DENIED`; con ROLE_ADMIN → 201.
- `GET /api/notifications?userId=<ajeno>` con ROLE_USER → 403; propio → 200; sin token → 401.
- **Auditoría product-ms**: crear producto como admin con `x-user-id: cc…99` falsa → en BD
  `cambiado_por` = `aaaaaaaa-…` (el sub del admin), la cabecera se ignoró.
- **Regresión fase 5**: push WEB admin→user entregado por SSE al emitter registrado por sub.

Nota de la Task 7: los controllers implementan interfaces OpenAPI (interfaceOnly) y no pueden
declarar parámetros nuevos → el starter ganó `CurrentUser.fromContext()` (mismo contrato que el
resolver). Fix colado en el chunk 3: `@Slf4j` en los use cases de product-ms (de 01dc980)
violaba su ArchitectureTest → Logger manual (mismo criterio que order-ms).

---

## Chunk 1 — La plataforma: agregador + BOM + `arqui-security-starter`

### Task 1: Esqueleto de `arqui-platform` (padre + BOM + módulo starter vacío)

**Files:**
- Create: `arqui-platform/pom.xml` (padre agregador)
- Create: `arqui-platform/arqui-platform-bom/pom.xml`
- Create: `arqui-platform/arqui-security-starter/pom.xml`
- Create: `arqui-platform/README.md` (esqueleto; se completa en Task 5)
- Create: `arqui-platform/.gitignore` (copiar del de notification-ms)

- [x] **Step 1.1:** Leer la versión EXACTA de Boot y Java en `arqui-notification-ms/pom.xml`
  (parent `spring-boot-starter-parent` y `<java.version>`); usar las mismas.

- [x] **Step 1.2:** Padre `arqui-platform/pom.xml` — GAV
  `es.ugarrio.arqui:arqui-platform:0.1.0-SNAPSHOT`, `<packaging>pom</packaging>`, parent
  `spring-boot-starter-parent` (misma versión que los micros), módulos `arqui-platform-bom` y
  `arqui-security-starter`. El plugin `spring-boot-maven-plugin` NO repackagea (son librerías):
  no declararlo o `<skip>true</skip>`.

- [x] **Step 1.3:** BOM `arqui-platform-bom/pom.xml` — `<packaging>pom</packaging>`, SIN parent
  de Boot (BOM puro), `dependencyManagement` con los starters de la familia:

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>es.ugarrio.arqui</groupId>
    <artifactId>arqui-platform-bom</artifactId>
    <version>0.1.0-SNAPSHOT</version>
    <packaging>pom</packaging>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>es.ugarrio.arqui</groupId>
                <artifactId>arqui-security-starter</artifactId>
                <version>0.1.0-SNAPSHOT</version>
            </dependency>
            <dependency>
                <groupId>es.ugarrio.arqui</groupId>
                <artifactId>arqui-observability-starter</artifactId>
                <version>0.1.0-SNAPSHOT</version>
            </dependency>
        </dependencies>
    </dependencyManagement>
</project>
```

  (La entrada del observability-starter se declara ya aunque el módulo llegue en el Chunk 4:
  el BOM es el catálogo de la familia; si el orden de build lo impide, añadirla en la Task 14
  y anotarlo.)

- [x] **Step 1.4:** Pom del starter de seguridad (módulo hijo del padre):

```xml
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-autoconfigure</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework</groupId>
        <artifactId>spring-webmvc</artifactId>
        <scope>provided</scope> <!-- el resolver solo aplica si el micro es MVC -->
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
        <scope>test</scope> <!-- contexto MVC de los tests -->
    </dependency>
</dependencies>
```

- [x] **Step 1.5:** `cd arqui-platform && JAVA_HOME=$(/usr/libexec/java_home -v 25) mvn install -q`
  → BUILD SUCCESS (3 artefactos en el repo local, jars planos).

- [x] **Step 1.6: Commit** — `git commit -m "feat(platform): agregador arqui-platform con BOM y esqueleto del security starter"`.

### Task 2: `CurrentUser`

**Files:**
- Create: `arqui-platform/arqui-security-starter/src/main/java/com/arqui/platform/security/CurrentUser.java`
- Test: `arqui-platform/arqui-security-starter/src/test/java/com/arqui/platform/security/CurrentUserTest.java`

- [x] **Step 2.1: Tests que fallan** (construir un `Jwt` de test con
  `Jwt.withTokenValue("t").header("alg","RS256").subject(...).claim(...)...build()`):

```java
@Test
void seConstruyeDesdeLosClaimsDelJwt() {
    Jwt jwt = jwtConSubEmailYRoles("11111111-1111-1111-1111-111111111111",
            "ana@example.com", List.of("ROLE_USER", "ROLE_ADMIN"));

    CurrentUser user = CurrentUser.from(jwt);

    assertThat(user.userId()).isEqualTo(UUID.fromString("11111111-1111-1111-1111-111111111111"));
    assertThat(user.email()).isEqualTo("ana@example.com");
    assertThat(user.roles()).containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
    assertThat(user.isAdmin()).isTrue();
}

@Test
void sinRolesQuedaConjuntoVacio() { ... }       // claim roles ausente → Set.of(), isAdmin false
@Test
void subQueNoEsUuidLanza() { ... }              // IllegalArgumentException (token malformado ≠ NPE críptico)
```

- [x] **Step 2.2:** Verificar FAIL (no compila).

- [x] **Step 2.3: Implementar:**

```java
package es.ugarrio.arqui.platform.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Identidad de la petición, derivada SIEMPRE del JWT validado (nunca de cabeceras:
 * x-user-id es falsificable si se accede al micro sin pasar por el gateway).
 * Claims reales de user-ms: sub = userId (UUID), email, roles (con prefijo ROLE_).
 * El token no lleva nombre: quien lo necesite, que consulte user-ms con el userId.
 */
public record CurrentUser(UUID userId, String email, Set<String> roles) {

    public static CurrentUser from(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return new CurrentUser(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString("email"),
                roles == null ? Set.of() : Set.copyOf(roles));
    }

    public boolean isAdmin() {
        return roles.contains("ROLE_ADMIN");
    }
}
```

- [x] **Step 2.4:** Tests → PASS. **Step 2.5: Commit.**

### Task 3: Auto-configuración de seguridad (converter + chain por defecto)

**Files:**
- Create: `arqui-platform/arqui-security-starter/src/main/java/com/arqui/platform/security/ArquiSecurityAutoConfiguration.java`
- Create: `arqui-platform/arqui-security-starter/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Test: `arqui-platform/arqui-security-starter/src/test/java/com/arqui/platform/security/ArquiSecurityAutoConfigurationTest.java`

- [x] **Step 3.1: Tests que fallan** — con `WebApplicationContextRunner` + la autoconfig:

```java
@Test
void exponeElConverterDeRolesYElChainPorDefecto() {
    contextRunner().run(ctx -> {
        assertThat(ctx).hasSingleBean(JwtAuthenticationConverter.class);
        assertThat(ctx).hasSingleBean(SecurityFilterChain.class);
    });
}

@Test
void unChainPropioRetiraElDelStarter() {
    contextRunner().withUserConfiguration(ChainPropio.class).run(ctx -> {
        assertThat(ctx).hasSingleBean(SecurityFilterChain.class);
        assertThat(ctx.getBean(SecurityFilterChain.class)).isSameAs(ctx.getBean(ChainPropio.class).chain);
    });
}

@Test
void elConverterLeeElClaimRolesSinPrefijo() {
    // convert(jwt con roles=[ROLE_ADMIN]) → authorities contiene exactamente ROLE_ADMIN
}
```

  (El runner necesita `JwtDecoder` mockeado como bean de usuario — el real exigiría
  `jwk-set-uri`; documentarlo en el test.)

- [x] **Step 3.2:** FAIL. **Step 3.3: Implementar:**

```java
package es.ugarrio.arqui.platform.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Seguridad estándar de los micros arqui (fase 6): resource server JWT contra el JWKS de
 * user-ms, identidad del token validado. El chain por defecto cubre al micro sin reglas
 * propias (actuator/swagger abiertos, resto autenticado); un micro con matchers por rol
 * (p. ej. order-ms) declara SU SecurityFilterChain y este se retira solo — pero sigue
 * reutilizando el converter de roles, que es la pieza que no debe divergir jamás.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSecurity
@EnableMethodSecurity
public class ArquiSecurityAutoConfiguration {

    /** El claim `roles` de user-ms ya trae el prefijo ROLE_; no se añade otro. */
    @Bean
    @ConditionalOnMissingBean
    public JwtAuthenticationConverter arquiJwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain arquiDefaultSecurityFilterChain(
            HttpSecurity http, JwtAuthenticationConverter converter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/**").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/webjars/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }
}
```

  `AutoConfiguration.imports`: una línea por autoconfig (FQN).

  OJO: `@EnableMethodSecurity` aquí habilita `@PreAuthorize` en TODOS los adoptantes —
  verificar en la adopción que ningún micro lo re-declara (duplicarlo no rompe, pero sobra).

- [x] **Step 3.4:** PASS. **Step 3.5: Commit.**

### Task 4: Inyección de `CurrentUser` en controllers

**Files:**
- Create: `arqui-platform/arqui-security-starter/src/main/java/com/arqui/platform/security/CurrentUserArgumentResolver.java`
- Create: `arqui-platform/arqui-security-starter/src/main/java/com/arqui/platform/security/ArquiSecurityWebMvcConfiguration.java` (registra el resolver; misma `AutoConfiguration.imports`)
- Test: `arqui-platform/arqui-security-starter/src/test/java/com/arqui/platform/security/CurrentUserArgumentResolverTest.java`

- [x] **Step 4.1: Tests que fallan** — `supportsParameter` true solo para `CurrentUser`;
  `resolveArgument` con un `JwtAuthenticationToken` en el SecurityContext devuelve el
  `CurrentUser` correcto; sin autenticación JWT lanza (401 implícito, no NPE).

- [x] **Step 4.2:** FAIL. **Step 4.3: Implementar:**

```java
public class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return CurrentUser.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav,
                                  NativeWebRequest request, WebDataBinderFactory binderFactory) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return CurrentUser.from(jwtAuth.getToken());
        }
        throw new AuthenticationCredentialsNotFoundException(
                "CurrentUser requiere una peticion autenticada con JWT");
    }
}
```

```java
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ArquiSecurityWebMvcConfiguration implements WebMvcConfigurer {
    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUserArgumentResolver());
    }
}
```

- [x] **Step 4.4:** PASS; `mvn install` de arqui-platform completo verde. **Step 4.5: Commit.**

### Task 5: README de la plataforma

- [x] **Step 5.1:** `arqui-platform/README.md` con: qué es la plataforma y su regla de oro
  (un starter = una capacidad; nada de dominio, DTOs de negocio ni utilidades "ya que
  estamos"), cómo adopta un micro (importar el BOM + declarar starters sin versión + su
  `jwk-set-uri`), cuándo declarar chain propio, y el versionado (una versión de familia; los
  micros suben cambiando solo la del BOM). Commit `docs(platform): README de adopción`.

---

## Chunk 2 — Adopción en notification-ms + fix de identidad (el hallazgo de la review)

### Task 6: notification-ms adopta el BOM y el starter

**Files:**
- Modify: pom de notification-ms (donde viva hoy la dep de oauth2-resource-server): importar
  `arqui-platform-bom` en `dependencyManagement` (type pom, scope import) + dependencia
  `arqui-security-starter` SIN versión; retirar la dep directa de oauth2-resource-server si
  queda redundante
- Delete: `arqui-notification-ms/arqui-notification-ms-boot/src/main/java/com/empresa/notification/config/SecurityConfig.java`

- [x] **Step 6.1:** BOM + dependencia, borrar `SecurityConfig` (su chain es idéntico al del
  starter), `mvn test` del micro → verde. El `jwk-set-uri` de los yaml no se toca.
- [x] **Step 6.2:** Arrancar en local y `curl` al stream vía gateway con JWT → 200 y `:ping`
  (smoke de que el chain del starter funciona igual).
- [x] **Step 6.3: Commit.**

### Task 7: identidad del token en el controller (adiós `x-user-id`)

**Files:**
- Modify: `arqui-notification-ms/.../rest/controller/NotificationRestController.java`
- Modify: `arqui-notification-ms/.../openapi/notification-api.yaml` (quitar el header
  `x-user-id` del contrato; los endpoints de usuario operan sobre "mi" identidad)
- Test: ampliar `NotificationRestControllerSseCatchUpTest` + tests nuevos de autorización

- [x] **Step 7.1: Tests que fallan:**
  - stream: el userId registrado en el registry es el `sub` del JWT (no una cabecera).
  - `GET /notifications` con ROLE_USER y `userId` ajeno → 403 explícito.
  - `markAsRead` de una notificación de OTRO userId → 403/404 (leer la notificación y comparar
    `getUserId()` con el sub ANTES de marcar).
  - `POST /notifications` con ROLE_USER → 403; con ROLE_ADMIN → 201
    (`@PreAuthorize("hasRole('ADMIN')")` en send y bulk — method security ya activa vía starter).
- [x] **Step 7.2:** FAIL. **Step 7.3:** Implementar con `CurrentUser` inyectado
  (`streamNotifications(CurrentUser user)`); las queries usan `user.userId()`; los checks de
  admin con `user.isAdmin()` o `@PreAuthorize`.
- [x] **Step 7.4:** `mvn test` del micro completo → verde. **Step 7.5: Commit.**

### Task 8: verificación en vivo del fix

- [x] **Step 8.1:** Con gateway + user-ms + notification-ms arrancados: login como user, stream
  vía gateway → sigue funcionando (la web NO cambia: ya manda el Bearer).
- [x] **Step 8.2:** Ataques que ahora fallan (documentar salida):
  `curl :8082/notifications/stream -H "Authorization: Bearer <jwt-user>" -H "x-user-id: <uuid-ajeno>"`
  → el stream abierto es el del PROPIO sub (la cabecera se ignora);
  `POST /api/notifications` con JWT de user → 403.
- [x] **Step 8.3: Commit** de cualquier ajuste + nota en el plan.

---

## Chunk 3 — Seguridad en el resto de micros Boot 4

### Task 9: order-ms (conserva su chain, adopta BOM + converter + CurrentUser)

**Files:**
- Modify: pom del boot de order-ms (BOM import + dependencia starter sin versión)
- Modify: `arqui-order-ms/arqui-order-ms-boot/src/main/java/com/arqui/order/boot/config/SecurityConfig.java` —
  borrar el `jwtAuthenticationConverter()` privado; inyectar el bean del starter en el chain
  propio (que se queda: matchers por rol + entry points JSON son suyos)
- Modify/Delete: `arqui-order-ms/.../rest/AuthenticatedUser.java` — sustituir por `CurrentUser`
  del starter en sus usos (grep de referencias) y borrar la clase
- Test: `mvn test` completo (ArchUnit incluido: verificar que la dependencia nueva no viola
  reglas de paquetes)

- [x] **Step 9.1-9.4:** BOM+dependencia → refactor → tests verdes → commit.

### Task 10: product-ms (adopta + quita `x-user-id` de la auditoría)

**Files:**
- Modify: pom + `SecurityConfig` de product-ms (mismo criterio que order-ms: si su chain solo
  difiere en matchers, conservarlo con el converter del starter; si es idéntico al default,
  borrarlo)
- Modify: `ProductController` — el `createdBy`/auditoría sale de `CurrentUser.userId()`, no de
  la cabecera; ajustar `CreateProductCommand` si tipaba el header
- Test: los del módulo rest de product-ms

- [x] **Step 10.1-10.4:** ídem patrón Task 9.

### Task 11: billing-ms

- [x] **Step 11.1:** Mismo patrón (leer su SecurityConfig primero; no usa `x-user-id`, así que
  solo BOM + converter/chain). `mvn test` verde. Commit.

### Task 12: gateway — degradar `x-user-id` a conveniencia

**Files:**
- Modify: javadoc de `arqui-gateway/src/main/java/com/empresa/gateway/filter/UserIdPropagationFilter.java`

- [x] **Step 12.1:** Documentar que desde fase 6 la cabecera es solo trazabilidad/debug: los
  micros derivan la identidad del JWT y la ignoran como fuente de verdad. NO se borra el filtro
  (sigue limpiando la cabecera entrante: defensa en profundidad). Commit.

---

## Chunk 4 — `arqui-observability-starter`

> Absorbe el patrón Boot 4 de docs/observability.md (plantilla notification-ms). Lo que queda
> en cada micro: sus toggles ON de `-local`, el sampling, los `observation-enabled` de Kafka
> y el patrón de consola de su logback. Lo que se va al starter: deps con versión alineada,
> instalación del appender, defaults OFF y el fragmento logback del appender OTEL.

### Task 13: el módulo del starter

**Files:**
- Modify: `arqui-platform/pom.xml` (añadir el módulo)
- Create: `arqui-platform/arqui-observability-starter/pom.xml`
- Create: `.../src/main/java/com/arqui/platform/observability/ArquiObservabilityAutoConfiguration.java`
- Create: `.../src/main/java/com/arqui/platform/observability/ArquiObservabilityDefaults.java` (`EnvironmentPostProcessor`)
- Create: `.../src/main/resources/arqui-observability-logback.xml` (fragmento includable)
- Create: `.../src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Create: `.../src/main/resources/META-INF/spring.factories` (el `EnvironmentPostProcessor` se registra aquí, no en imports)
- Test: `.../src/test/java/com/arqui/platform/observability/ArquiObservabilityAutoConfigurationTest.java`

- [ ] **Step 13.1:** Pom del módulo: `spring-boot-starter-opentelemetry` +
  `io.opentelemetry.instrumentation:opentelemetry-logback-appender-1.0:2.28.1-alpha`
  (LA REGLA: versión del appender = la del SDK OTel del BOM de Boot — verificar con
  `mvn dependency:tree` que SDK y `api-incubator` van a la par; si el Boot de los micros no
  fuera 4.1/SDK 1.62, recalcular con la regla 2.N ↔ SDK 1.(N+34) de docs/observability.md).

- [ ] **Step 13.2: Tests que fallan** — contexto con la autoconfig y un `OpenTelemetry` de
  test: existe el bean instalador y se invoca `OpenTelemetryAppender.install` (verificable
  instalando y comprobando que el appender estático quedó poblado, o vía spy del initializer);
  el `EnvironmentPostProcessor` aporta los defaults OFF con precedencia MÍNIMA (un property
  source del micro los sobreescribe).

- [ ] **Step 13.3: Implementar:**

```java
/**
 * Observabilidad estándar (fase 6): instala el appender OTel de logback sobre el
 * OpenTelemetry del contexto — sin esto los logs se descartan EN SILENCIO
 * (docs/observability.md, patrón Boot 4 §3). Las señales van OFF por defecto
 * (ArquiObservabilityDefaults): cada micro las enciende en su perfil local/cloud.
 */
@AutoConfiguration
@ConditionalOnClass(OpenTelemetryAppender.class)
public class ArquiObservabilityAutoConfiguration {

    @Bean
    @ConditionalOnBean(OpenTelemetry.class)
    InitializingBean arquiOtelLogbackInstaller(OpenTelemetry openTelemetry) {
        return () -> OpenTelemetryAppender.install(openTelemetry);
    }
}
```

```java
/** Defaults seguros para tests/CI: exports OFF salvo que el micro diga lo contrario. */
public class ArquiObservabilityDefaults implements EnvironmentPostProcessor {
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        Map<String, Object> defaults = Map.of(
                "management.otlp.metrics.export.enabled", "false",
                "management.tracing.export.enabled", "false",
                "management.logging.export.otlp.enabled", "false");
        env.getPropertySources().addLast(
                new MapPropertySource("arqui-observability-defaults", defaults));
    }
}
```

  Fragmento `arqui-observability-logback.xml` (los micros lo incluyen con UNA línea):

```xml
<included>
    <appender name="OTEL"
              class="io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender">
        <captureMdcAttributes>*</captureMdcAttributes>
    </appender>
</included>
```

- [ ] **Step 13.4:** PASS; `mvn install` de arqui-platform verde. **Step 13.5: Commit.**

### Task 14: adopción en notification-ms (plantilla) y verificación de señales

**Files:**
- Modify: pom del boot de notification-ms — sustituir `spring-boot-starter-opentelemetry` +
  appender por `arqui-observability-starter` (sin versión, vía BOM)
- Delete: su `OtelConfig` (lo aporta el starter)
- Modify: su `logback-spring.xml` — el appender OTEL local se sustituye por
  `<include resource="arqui-observability-logback.xml"/>` (la consola y el resto, intactos)
- Modify: su `application.yml` — retirar los `enabled: false` comunes que ahora aporta el
  starter (los ON de `-local` y los `observation-enabled` de Kafka NO se tocan)

- [ ] **Step 14.1:** Aplicar, `mvn test` verde, arrancar con la infra LGTM levantada y verificar
  las 3 señales como manda docs/observability.md §"Cómo verificar que un micro emite"
  (trazas en Tempo, logs con traceId en Loki, métricas en Prometheus).
- [ ] **Step 14.2: Commit.**

### Task 15: adopción en order-ms, product-ms, billing-ms y gateway

- [ ] **Step 15.1:** Mismo patrón por micro. En **product-ms**, retirar además el pin de
  `api-incubator` del pom padre y el appender `2.21.0-alpha` (el camino viejo del piloto —
  verificar con `mvn dependency:tree` que queda alineado vía starter). En el **gateway**
  (WebFlux): el starter aplica igual (no tiene nada servlet-only); sus particularidades
  (`spring.reactor.context-propagation: auto`, métricas por routeId) se quedan como están.
- [ ] **Step 15.2:** `mvn test` de cada micro; arranque + señales visibles por cada uno.
- [ ] **Step 15.3: Commit** (uno por micro o uno por lote, criterio del implementador).

### Task 16: catalog-ms — cerrar el pendiente LGTM (condicional)

- [ ] **Step 16.1:** Leer la versión de Boot de catalog-ms. Si es Boot 4: adoptar BOM +
  observability-starter + include de logback + toggles ON en su perfil local → verificar las
  3 señales (cierra el único pendiente del plan de observabilidad). Si NO es Boot 4:
  documentarlo en docs/observability.md y dejarlo fuera con nota.
- [ ] **Step 16.2: Commit.**

---

## Chunk 5 — Documentación y verificación E2E

### Task 17: docs transversales

**Files:**
- Modify: `docs/conventions.md` (sección plataforma: BOM + starters como forma canónica;
  chain propio solo con matchers; un starter = una capacidad)
- Modify: `docs/observability.md` (el patrón por-micro pasa a "adopta el starter"; conservar
  los gotchas como historia/racional)
- Modify: `docs/architecture.md` (si enumera seguridad/observabilidad por micro)
- Modify: `docs/index.md` (entrada del router al README de arqui-platform)
- Modify: `arqui-user-ms/docs/security_design.md` (nota: los resource servers consumen vía starter)
- Modify: `start-all.sh` / README raíz si documentan orden de build (arqui-platform se instala
  ANTES que los micros)

- [x] **Step 17.1:** Aplicar y commitear.

### Task 18: verificación E2E en local

- [x] **Step 18.1:** Arranque completo: login web, compra con toasts de fase 5 intactos
  (regresión), CMS crea producto (auditoría con el sub del admin).
- [x] **Step 18.2:** Repetir los ataques de la Task 8 contra cada micro tocado; salida documentada.
- [x] **Step 18.3:** Observabilidad post-migración: waterfall gateway→order-ms en Tempo, hitos
  de negocio con traceId en Loki, métricas de los 5 (o 6, con catalog) servicios en Prometheus.
- [x] **Step 18.4:** Actualizar el estado de este plan y commit final
  `docs(plan): fase 6 verificada E2E`.

---

## Fuera de alcance (documentado, no implementado)

- **catalog-ms — DEUDA detectada al cierre (2026-08-01), no decisión de este plan.** Es
  servlet y Boot 4, o sea que cumplía los requisitos del `arqui-security-starter`, pero este
  plan no lo nombró ni para incluirlo ni para excluirlo: se quedó fuera por omisión y sigue
  con su copia del `JwtGrantedAuthoritiesConverter`. Adoptarlo NO es trivial (catalog va en
  Boot 4.0.6 / Security 7.0.5 frente al 4.1 / 7.1.0 del starter) y es el mismo servicio que
  falta en LGTM por la misma razón de versión. Criterio y plan de ataque —agrupar la subida
  a Boot 4.1 con las dos adopciones— en
  [conventions.md](../conventions.md#plataforma-compartida-arqui-platform--bom--security-starter-fase-6).
- user-ms (Boot 3): adoptará ambos starters cuando migre a Boot 4; su emisión de tokens no cambia.
- `arqui-security-starter-reactive` para el gateway: hoy sería un módulo para un único
  consumidor — el gateway conserva su validación propia.
- Claims nuevos en el token (nombre, tenant): decisión de user-ms, no de la plataforma.
- mTLS / service mesh: la defensa de red va por infraestructura, no por código.
- Publicación a un registry (Artifactory/Nexus): mientras todo viva en el monorepo, el repo
  local de Maven basta; el BOM deja la puerta abierta.

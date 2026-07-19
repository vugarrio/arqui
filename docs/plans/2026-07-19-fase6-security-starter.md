# Fase 6 — Starter de seguridad e identidad desde el JWT · Plan de implementación

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** un starter compartido (`arqui-security-starter`) que centraliza la validación JWT y la
extracción tipada de la identidad (`CurrentUser`) en los 4 micros Boot 4, y de paso cierra el
hallazgo de seguridad de la review de fase 5: la identidad deja de venir de la cabecera
`x-user-id` (falsificable saltándose el gateway) y pasa a derivarse siempre del token validado.

**Architecture:** módulo Maven independiente con auto-configuración Spring Boot 4
(`@AutoConfiguration` + `AutoConfiguration.imports`): un `JwtAuthenticationConverter` único
(claim `roles`, sin prefijo — hoy copiado idéntico en 4 micros), un `SecurityFilterChain` por
defecto retirable (`@ConditionalOnMissingBean`), el record `CurrentUser {userId, email, roles}`
construido desde el `Jwt` del principal, y un `HandlerMethodArgumentResolver` para inyectarlo en
controllers. Los micros con reglas propias (order-ms) conservan su chain y consumen solo el
converter + resolver; los planos (notification-ms) borran su `SecurityConfig`.

**Tech Stack:** Java 25 + Spring Boot 4 (la MISMA versión que usan los micros — leerla de
`arqui-notification-ms/pom.xml`, no asumirla), `spring-boot-starter-oauth2-resource-server`,
JUnit 5 + `ApplicationContextRunner` para tests de auto-configuración.

**Decisiones de alcance (PO, 2026-07-19):**
- Starter **solo Boot 4**: notification-ms, order-ms, product-ms, billing-ms. user-ms (Boot 3,
  emisor del token) queda FUERA hasta su migración; el gateway (SCG reactivo) también — su
  `UserIdPropagationFilter` se conserva como conveniencia, pero deja de ser fuente de verdad.
- La identidad SIEMPRE del `sub` del JWT validado. `x-user-id` desaparece como entrada de los
  controllers de notification-ms y product-ms.
- `POST /notifications` y `POST /notifications/bulk` pasan a **ROLE_ADMIN** (ningún flujo de
  usuario los usa: las notificaciones reales nacen de eventos Kafka). `GET /notifications`,
  el stream y `markAsRead` fuerzan `userId == sub` para ROLE_USER (admin exento en GET).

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
- El claim set real de user-ms (`JwtTokenAdapter`): `sub` = userId (UUID), `email`, `roles`
  (lista CON prefijo `ROLE_`). **No hay claim de nombre** → `CurrentUser` no lleva fullName.
- El `jwtAuthenticationConverter()` privado está copiado carácter a carácter en los 4
  SecurityConfig (claim `roles`, prefijo `""`).
- order-ms ya deriva la identidad del token (`AuthenticatedUser.java`, rest) — es el patrón a
  generalizar; su SecurityConfig además define matchers por rol y entry points JSON propios.
- notification-ms usa `x-user-id` en el stream/queries del `NotificationRestController`;
  product-ms lo usa en `ProductController`/`CreateProductCommand` (auditoría createdBy).
- Los micros son proyectos Maven independientes (groupIds distintos) que se consumen del
  repo local (`mvn install`): el starter será otro proyecto raíz más, instalado antes que ellos.

**Rama de trabajo:** `claude/fase6-security-starter` (crear desde main al empezar).

---

## Chunk 1 — El starter (`arqui-security-starter`)

### Task 1: Esqueleto del proyecto

**Files:**
- Create: `arqui-security-starter/pom.xml`
- Create: `arqui-security-starter/README.md` (esqueleto; se completa en Task 5)
- Create: `arqui-security-starter/.gitignore` (copiar del de notification-ms)

- [ ] **Step 1.1:** Leer la versión EXACTA de Boot y Java en `arqui-notification-ms/pom.xml`
  (parent `spring-boot-starter-parent` y `<java.version>`); usar las mismas.

- [ ] **Step 1.2:** `pom.xml` — GAV `com.arqui.platform:arqui-security-starter:0.1.0-SNAPSHOT`,
  parent `spring-boot-starter-parent` (misma versión que los micros), packaging jar:

```xml
<dependencies>
    <!-- compileOnly conceptual: el starter no arrastra el servidor web -->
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
        <scope>test</scope> <!-- para el contexto MVC de los tests -->
    </dependency>
</dependencies>
```

  (El plugin `spring-boot-maven-plugin` NO se hereda con repackage: es una librería, añadir
  `<skip>true</skip>` o no declararlo. Verificar que `mvn install` produce un jar plano.)

- [ ] **Step 1.3:** Compilar vacío: `cd arqui-security-starter && JAVA_HOME=$(/usr/libexec/java_home -v 25) mvn install -q` → BUILD SUCCESS.

- [ ] **Step 1.4: Commit** — `git commit -m "feat(security-starter): esqueleto del proyecto"`.

### Task 2: `CurrentUser`

**Files:**
- Create: `arqui-security-starter/src/main/java/com/arqui/platform/security/CurrentUser.java`
- Test: `arqui-security-starter/src/test/java/com/arqui/platform/security/CurrentUserTest.java`

- [ ] **Step 2.1: Tests que fallan** (construir un `Jwt` de test con `Jwt.withTokenValue("t").header("alg","RS256").subject(...).claim(...)...build()`):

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

- [ ] **Step 2.2:** Verificar FAIL (no compila).

- [ ] **Step 2.3: Implementar:**

```java
package com.arqui.platform.security;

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

- [ ] **Step 2.4:** Tests → PASS. **Step 2.5: Commit.**

### Task 3: Auto-configuración (converter + chain por defecto)

**Files:**
- Create: `arqui-security-starter/src/main/java/com/arqui/platform/security/ArquiSecurityAutoConfiguration.java`
- Create: `arqui-security-starter/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Test: `arqui-security-starter/src/test/java/com/arqui/platform/security/ArquiSecurityAutoConfigurationTest.java`

- [ ] **Step 3.1: Tests que fallan** — con `WebApplicationContextRunner` + la autoconfig:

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

- [ ] **Step 3.2:** FAIL. **Step 3.3: Implementar** (el código de la conversación de diseño,
  ajustado a lo verificado):

```java
package com.arqui.platform.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.Customizer;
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

  `AutoConfiguration.imports`: una línea con el FQN de la clase.

  OJO: `@EnableMethodSecurity` aquí habilita `@PreAuthorize` en TODOS los adoptantes —
  verificar en la adopción que ningún micro lo re-declara (duplicarlo no rompe, pero sobra).

- [ ] **Step 3.4:** PASS. **Step 3.5: Commit.**

### Task 4: Inyección de `CurrentUser` en controllers

**Files:**
- Create: `arqui-security-starter/src/main/java/com/arqui/platform/security/CurrentUserArgumentResolver.java`
- Create: `arqui-security-starter/src/main/java/com/arqui/platform/security/ArquiSecurityWebMvcConfiguration.java` (registra el resolver; misma `AutoConfiguration.imports`)
- Test: `arqui-security-starter/src/test/java/com/arqui/platform/security/CurrentUserArgumentResolverTest.java`

- [ ] **Step 4.1: Tests que fallan** — `supportsParameter` true solo para `CurrentUser`;
  `resolveArgument` con un `JwtAuthenticationToken` en el SecurityContext devuelve el
  `CurrentUser` correcto; sin autenticación JWT lanza (401 implícito, no NPE).

- [ ] **Step 4.2:** FAIL. **Step 4.3: Implementar:**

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

- [ ] **Step 4.4:** PASS; `mvn install` del starter completo verde. **Step 4.5: Commit.**

### Task 5: README del starter

- [ ] **Step 5.1:** README con: qué hace, cómo adoptarlo (dependencia + `jwk-set-uri` en yaml),
  cuándo declarar chain propio (matchers por rol) y qué NO meter jamás en este módulo (nada de
  dominio, DTOs de negocio ni utilidades "ya que estamos" — el starter es seguridad o no es).
  Commit `docs(security-starter): README de adopción`.

---

## Chunk 2 — Adopción en notification-ms + fix de identidad (el hallazgo de la review)

### Task 6: notification-ms adopta el starter

**Files:**
- Modify: `arqui-notification-ms/pom.xml` (o el pom del módulo boot: donde viva la dep de oauth2-resource-server hoy) — añadir `com.arqui.platform:arqui-security-starter`
- Delete: `arqui-notification-ms/arqui-notification-ms-boot/src/main/java/com/empresa/notification/config/SecurityConfig.java`

- [ ] **Step 6.1:** Añadir la dependencia, borrar `SecurityConfig` (su chain es idéntico al del
  starter), `mvn test` del micro → verde. El `jwk-set-uri` ya está en los yaml: no se toca.
- [ ] **Step 6.2:** Arrancar el micro en local y `curl` al stream vía gateway con JWT → 200 y
  `:ping` (smoke de que el chain del starter funciona igual).
- [ ] **Step 6.3: Commit.**

### Task 7: identidad del token en el controller (adiós `x-user-id`)

**Files:**
- Modify: `arqui-notification-ms/.../rest/controller/NotificationRestController.java`
- Modify: `arqui-notification-ms/.../rest/.../openapi/notification-api.yaml` (quitar el header `x-user-id` del contrato; los endpoints de usuario operan sobre "mi" identidad)
- Test: ampliar `NotificationRestControllerSseCatchUpTest` + tests nuevos de autorización

- [ ] **Step 7.1: Tests que fallan:**
  - stream: el userId registrado en el registry es el `sub` del JWT (no una cabecera).
  - `GET /notifications` con ROLE_USER y `userId` ajeno en el query → 403 (o se ignora el
    parámetro y se fuerza el propio — decidir con el contrato; preferencia: 403 explícito).
  - `markAsRead` de una notificación de OTRO userId → 403/404 (leer la notificación y
    comparar `getUserId()` con el sub ANTES de marcar).
  - `POST /notifications` con ROLE_USER → 403; con ROLE_ADMIN → 201 (`@PreAuthorize("hasRole('ADMIN')")`
    en send y bulk — method security ya activa vía starter).
- [ ] **Step 7.2:** FAIL. **Step 7.3:** Implementar con `CurrentUser` inyectado
  (`public SseEmitter streamNotifications(CurrentUser user)`); el filtro de queries usa
  `user.userId()`; los checks de admin con `user.isAdmin()` o `@PreAuthorize`.
- [ ] **Step 7.4:** `mvn test` del micro completo → verde. **Step 7.5: Commit.**

### Task 8: verificación en vivo del fix

- [ ] **Step 8.1:** Con gateway + user-ms + notification-ms arrancados: login como user, stream
  vía gateway → sigue funcionando (la web NO cambia: el gateway ya mandaba el Bearer).
- [ ] **Step 8.2:** Ataques que ahora fallan (documentar salida):
  `curl :8082/notifications/stream -H "Authorization: Bearer <jwt-user>" -H "x-user-id: <uuid-ajeno>"`
  → el stream abierto es el del PROPIO sub (la cabecera se ignora);
  `POST /api/notifications` con JWT de user → 403.
- [ ] **Step 8.3: Commit** de cualquier ajuste + nota en el plan.

---

## Chunk 3 — Adopción en el resto de micros Boot 4

### Task 9: order-ms (conserva su chain, adopta converter + CurrentUser)

**Files:**
- Modify: pom del boot de order-ms (dependencia starter)
- Modify: `arqui-order-ms/arqui-order-ms-boot/src/main/java/com/arqui/order/boot/config/SecurityConfig.java` — borrar el `jwtAuthenticationConverter()` privado; inyectar el bean del starter en el chain propio (que se queda: matchers por rol + entry points JSON son suyos)
- Modify/Delete: `arqui-order-ms/.../rest/AuthenticatedUser.java` — sustituir por `CurrentUser` del starter en sus usos (grep de referencias) y borrar la clase
- Test: `mvn test` completo (ArchUnit incluido: verificar que la dependencia nueva no viola reglas de paquetes)

- [ ] **Step 9.1-9.4:** dependencia → refactor → tests verdes → commit.

### Task 10: product-ms (adopta + quita `x-user-id` de la auditoría)

**Files:**
- Modify: pom + `SecurityConfig` de product-ms (mismo criterio que order-ms: si su chain solo
  difiere en matchers, conservarlo con el converter del starter; si es idéntico al default, borrarlo)
- Modify: `ProductController` — el `createdBy`/auditoría sale de `CurrentUser.userId()`, no de la cabecera; ajustar `CreateProductCommand` si tipaba el header
- Test: los del módulo rest de product-ms

- [ ] **Step 10.1-10.4:** ídem patrón Task 9.

### Task 11: billing-ms

- [ ] **Step 11.1:** Mismo patrón (leer su SecurityConfig primero; no usa `x-user-id`, así que
  solo converter/chain). `mvn test` verde. Commit.

### Task 12: gateway — degradar `x-user-id` a conveniencia

**Files:**
- Modify: javadoc de `arqui-gateway/src/main/java/com/empresa/gateway/filter/UserIdPropagationFilter.java`

- [ ] **Step 12.1:** Documentar que desde fase 6 la cabecera es solo trazabilidad/debug: los
  micros derivan la identidad del JWT y la ignoran como fuente de verdad. NO se borra el filtro
  (sigue limpiando la cabecera entrante, lo cual es defensa en profundidad). Commit.

---

## Chunk 4 — Documentación y verificación E2E

### Task 13: docs transversales

**Files:**
- Modify: `docs/conventions.md` (sección seguridad: el starter es la forma canónica; chain propio solo con matchers)
- Modify: `docs/architecture.md` (si enumera la seguridad por micro)
- Modify: `docs/index.md` (entrada del router al README del starter)
- Modify: `arqui-user-ms/docs/security_design.md` — nota de que los resource servers consumen vía starter
- Modify: `start-all.sh` / README raíz si documentan orden de build (el starter se instala antes que los micros)

- [ ] **Step 13.1:** Aplicar y commitear.

### Task 14: verificación E2E en local

- [ ] **Step 14.1:** `start-all` (o arranque manual): login web, compra con toasts de fase 5
  intactos (regresión), CMS crea producto (auditoría con el sub del admin).
- [ ] **Step 14.2:** Repetir los ataques de la Task 8 contra cada micro tocado; salida documentada.
- [ ] **Step 14.3:** Actualizar el estado de este plan y commit final
  `docs(plan): fase 6 verificada E2E`.

---

## Fuera de alcance (documentado, no implementado)

- user-ms (Boot 3): adoptará el starter cuando migre a Boot 4; su emisión de tokens no cambia.
- Gateway reactivo: el starter es servlet/MVC; un `arqui-security-starter-reactive` solo si
  algún día hay más de un servicio reactivo (hoy sería un módulo para un único consumidor).
- Claims nuevos en el token (nombre, tenant): decisión de user-ms, no de este starter.
- mTLS / service mesh: la defensa de red va por infraestructura, no por código.

# arqui-platform

Plataforma compartida del monorepo `arqui`: un proyecto Maven agregador con el BOM de la
familia y los starters transversales que los micros Boot 4 consumen.

| Módulo | Qué aporta |
|---|---|
| `arqui-platform-bom` | BOM importable: fija las versiones de todos los starters de la familia |
| `arqui-security-starter` | Resource server JWT contra el JWKS de user-ms: converter de roles único, chain por defecto retirable, `CurrentUser` inyectable |

> La observabilidad NO es un starter (decisión PO, 2026-07-20: se implementó y se
> descartó): cada micro sigue el patrón por-micro de
> [docs/observability.md](../docs/observability.md).

## Regla de oro

**Un starter = una capacidad transversal.** Aquí no entra dominio, ni DTOs de negocio, ni
utilidades "ya que estamos". Si una pieza solo la necesita un micro, vive en ese micro; si es
negocio, no es plataforma.

## Cómo adopta un micro

1. **Instalar la plataforma** (una vez por máquina, antes de compilar los micros):

   ```bash
   cd arqui-platform && JAVA_HOME=$(/usr/libexec/java_home -v 25) mvn install
   ```

2. **Importar el BOM** en el `dependencyManagement` del micro (el pom del bootstrap, donde vivan
   las deps de infraestructura):

   ```xml
   <dependencyManagement>
       <dependencies>
           <dependency>
               <groupId>com.arqui.platform</groupId>
               <artifactId>arqui-platform-bom</artifactId>
               <version>0.1.0-SNAPSHOT</version>
               <type>pom</type>
               <scope>import</scope>
           </dependency>
       </dependencies>
   </dependencyManagement>
   ```

3. **Declarar los starters SIN versión** (la fija el BOM — un micro nunca fija versiones de
   la familia por su cuenta):

   ```xml
   <dependency>
       <groupId>com.arqui.platform</groupId>
       <artifactId>arqui-security-starter</artifactId>
   </dependency>
   ```

4. **Configurar el JWKS** en el `application.yml` del micro (el starter no lo adivina):

   ```yaml
   spring:
     security:
       oauth2:
         resourceserver:
           jwt:
             jwk-set-uri: http://localhost:8081/.well-known/jwks.json
   ```

## Qué te da el security starter

- **Chain por defecto**: stateless, CSRF off, `/actuator/**` y swagger abiertos, todo lo
  demás autenticado con JWT. Cubre al micro sin reglas de autorización propias.
- **Converter de roles único** (`JwtAuthenticationConverter`): lee el claim `roles` de
  user-ms tal cual (ya trae prefijo `ROLE_`). Es la pieza que no debe divergir jamás entre
  micros.
- **`CurrentUser`** (`userId`, `email`, `roles`) inyectable como parámetro de controller:
  la identidad sale SIEMPRE del `sub` del JWT validado, nunca de cabeceras (`x-user-id` es
  falsificable si se accede al micro sin pasar por el gateway).
- **`@EnableMethodSecurity`** ya activo: `@PreAuthorize("hasRole('ADMIN')")` funciona sin
  declarar nada más.

### ¿Cuándo declarar un chain propio?

Cuando el micro necesita matchers por rol o entry points propios (p. ej. order-ms: respuestas
JSON de error y rutas por rol). Declara tu `SecurityFilterChain` y el del starter se retira
solo (`@ConditionalOnMissingBean`); inyecta el `JwtAuthenticationConverter` del starter en tu
chain — el converter NO se reimplementa.

```java
@Bean
SecurityFilterChain miChain(HttpSecurity http, JwtAuthenticationConverter converter) { ... }
```

## Versionado

Una sola versión para toda la familia (`0.1.0-SNAPSHOT`). Los micros suben de versión de
plataforma cambiando SOLO la versión del BOM importado; nunca hay versiones mezcladas de
starters. Mientras el monorepo se construya en local no hay publicación a registry: el repo
local de Maven basta (el BOM deja la puerta abierta).

## Fuera de alcance

- user-ms (Boot 3, emisor del token): adoptará los starters cuando migre a Boot 4.
- Variante reactiva del security starter: el gateway (WebFlux) conserva su validación propia.
- Claims nuevos del token (nombre, tenant): decisión de user-ms, no de la plataforma.

# Seguridad: estado actual y migración futura a OAuth2/OIDC

> **Estado: FUTURO, SIN DECIDIR.** Este doc explica cómo funciona la seguridad hoy (fase 0,
> implementada) y cómo sería la migración a OAuth2/OIDC con Keycloak (+ Google federado).
> La decisión de implementarlo se tomará después de la tienda (fases 1-3). El detalle
> interno de user-ms vive en
> [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md).

![Seguridad actual vs OAuth2 con Keycloak](img/seguridad-actual-vs-oauth2.svg)

## Cómo funciona hoy (fase 0, implementado)

user-ms juega dos papeles a la vez: **proveedor de identidad** (contraseñas bcrypt en
`userdb`, login, emisión de tokens) y **servicio de perfil** (datos del usuario, direcciones).

![Seguridad actual de arqui: el navegador hace login por el gateway y user-ms le devuelve access y refresh token firmados RS256; el navegador manda el Bearer en cada petición, el gateway lo valida contra el JWKS y lo reenvía a product, order, billing y notification, que lo vuelven a validar con arqui-security-starter descargando el JWKS directamente de user-ms y sacan la identidad del sub; notification-ms llama a user-ms con la cuenta de servicio svc-notification; el banco mock, un adapter dentro de order-ms, llama al callback directo y sin JWT, firmado con HMAC-SHA256](assets/seguridad.svg)

*Generado por `scripts/gen-seguridad-svg.py`: si cambia la seguridad, edita el script y regenera.*

1. La SPA manda email+contraseña a `POST /api/auth/login` del gateway (ruta pública), que la
   enruta a `POST /auth/login` de user-ms.
2. user-ms valida el hash bcrypt y emite dos JWT firmados **RS256 con su clave privada**:
   access token (15 min; claims `sub`, `email`, `roles`) y refresh token (1 día, claim
   `type: refresh`).
3. La SPA envía el access token en `Authorization: Bearer` al gateway, que lo valida y lo
   reenvía tal cual al micro.
4. Cada micro valida la **firma** contra el JWKS público de user-ms
   (`GET /.well-known/jwks.json`) — descarga la clave una vez y la cachea; no llama a
   user-ms por petición.

**Por qué esto ya es "OAuth2 con otra gorra":** al elegir RS256 + JWKS (en vez de secreto
HMAC compartido) adoptamos la forma exacta del estándar — un emisor con clave privada, un
JWKS público, y resource servers que solo validan firma. Keycloak funciona idéntico. La
consecuencia: **la migración casi no toca código de los micros.**

## Cómo valida un token cada micro (mecánica, implementado)

**No hay código de validación escrito a mano en los micros** — es el resource server
estándar de Spring Security. Las piezas, tomando notification-ms como ejemplo:

1. **Dependencia**: `spring-boot-starter-oauth2-resource-server` en el
   [pom del bootstrap](../arqui-notification-ms/arqui-notification-ms-bootstrap/pom.xml).
2. **Property**: `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` en
   [application-local.yml](../arqui-notification-ms/arqui-notification-ms-bootstrap/src/main/resources/application-local.yml)
   (en cloud, sin default: `${JWT_JWKS_URI}`). El autoconfig de Boot crea con ella un
   `NimbusJwtDecoder`.
3. **Activación**: en los micros Boot 4 la aporta el **`arqui-security-starter`** (fase 6 —
   [ArquiSecurityAutoConfiguration](../arqui-platform/arqui-security-starter/src/main/java/com/arqui/platform/security/ArquiSecurityAutoConfiguration.java)):
   `oauth2ResourceServer(...)` con un `JwtAuthenticationConverter` único que mapea el claim
   `roles` (que ya trae prefijo `ROLE_`) a authorities. Los micros con reglas propias por rol
   (order-ms, product-ms, billing-ms) conservan su `SecurityConfig` pero inyectan ese converter;
   notification-ms usa el chain por defecto del starter.

Flujo de una petición: llega `Authorization: Bearer eyJ...` → el `BearerTokenAuthenticationFilter`
(de Spring, en la filter chain) extrae el token → el decoder lee el `kid` de la cabecera JWT →
busca esa clave en el JWKS **descargado de user-ms la primera vez y cacheado** → verifica la
firma RSA **localmente, sin red** → si es válida (firma + expiración), construye el
`Authentication` con los roles.

**Diseño deliberado — validación descentralizada:** no existe ningún endpoint de user-ms al
que los micros llamen para preguntar "¿es válido este token?". Eso sería validación
centralizada: cada petición a cualquier micro generaría una llamada a user-ms (acoplamiento
temporal, user-ms como cuello de botella y punto único de fallo del sistema entero). En su
lugar, user-ms solo **publica su clave pública** y cada micro verifica firmas por su cuenta:
user-ms puede estar caído y los tokens ya emitidos se siguen validando.

**El JWKS no es un fichero, es un endpoint generado en runtime:**
[JwksController](../arqui-user-ms/arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security/src/main/java/com/empresa/user/infrastructure/security/JwksController.java)
construye el JSON (RFC 7517: módulo `n` y exponente `e` en Base64URL) al vuelo a partir de la
clave pública que gestiona
[RsaKeyProvider](../arqui-user-ms/arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security/src/main/java/com/empresa/user/infrastructure/security/RsaKeyProvider.java)
(PEMs por env, o par autogenerado al arrancar en local — por eso el JSON cambia en cada
reinicio local). Verlo en vivo: `curl http://localhost:8081/.well-known/jwks.json`.

**Matiz**: user-ms valida tokens para sus *propios* endpoints con un filtro custom JJWT
([JwtAuthenticationFilter](../arqui-user-ms/arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security/src/main/java/com/empresa/user/infrastructure/security/JwtAuthenticationFilter.java),
usa la clave pública directamente de memoria) — herencia histórica. En la migración a
Keycloak ese filtro se sustituye por el mismo resource server estándar de los demás micros.

## Cómo sería con Keycloak (objetivo)

- **El login sale de nuestro código.** La SPA redirige a la pantalla de Keycloak con
  **Authorization Code + PKCE** (el flujo correcto para SPAs; implicit está deprecado).
  Keycloak autentica y entrega access/refresh/ID token. El backend nunca ve contraseñas.
- **Micros**: cambian `jwk-set-uri` por `issuer-uri: http://.../realms/arqui`
  (autodescubre el JWKS vía OIDC). Único cambio de código: el converter de roles — Keycloak
  los emite en `realm_access.roles`, no en un claim `roles` plano. Desde la fase 6 ese
  converter vive en **un solo sitio** (`arqui-security-starter`), así que el cambio es
  puntual para todos los micros Boot 4, no repetido en cada `SecurityConfig`.
- **user-ms queda solo como servicio de perfil** (direcciones, datos de negocio, wishlist).
  Se retiran `/auth/login`, `/auth/refresh`, `JwtTokenAdapter`, `RsaKeyProvider` y el
  endpoint JWKS. El perfil se crea por **JIT provisioning**: primer login de un `sub`
  desconocido → se crea su fila.
- **Google = identity brokering dentro de Keycloak**: el botón "Entrar con Google" vive en
  la pantalla de Keycloak; los tokens que llegan a los micros siguen siendo del realm
  `arqui`, firmados por Keycloak. Añadir Google (o GitHub, o un LDAP corporativo) es
  configuración de Keycloak, **cero cambios en backend**. Un solo emisor de confianza,
  N formas de loguearse detrás.
- **Gateway**: token relay y validación en el edge; los micros re-validan (defensa en
  profundidad, principio 5 de [architecture.md](architecture.md#principios-de-comunicación-de-la-tienda)).
- **Refresh token**: pasa a gestionarlo Keycloak y es **revocable de verdad** (el refresh
  JWT stateless actual no lo es) — mejora de seguridad neta.

## Plan de migración (cuando se decida)

| Paso | Qué | Cambios en código |
|---|---|---|
| 1 | Keycloak en compose + realm `arqui` exportado a fichero (reproducible) + clients (SPA con PKCE) | ninguno |
| 2 | Micros: `issuer-uri` → Keycloak + converter de roles (`realm_access.roles`) | 1 línea de config + converter **en el `arqui-security-starter`, una vez** (Boot 4) |
| 3 | SPA: login por redirect (librería OIDC), fuera el formulario propio | frontend |
| 4 | user-ms: retirar emisión de tokens; JIT provisioning de perfil por `sub` | user-ms |
| 5 | Google como IdP federado (brokering) | solo config de Keycloak |

## Costes (sin maquillar)

1. **Keycloak es un producto que operar**: contenedor pesado (~500 MB+), su BD, realm
   exportado para reproducibilidad, theming del login si se quiere marca propia.
2. **Migrar usuarios existentes**: Keycloak no entiende hashes bcrypt de serie. Opciones:
   SPI de hashing custom, migración perezosa en primer login, o reset de contraseñas —
   con los 2 usuarios seed actuales, trivial.
3. **Una pieza más en el camino crítico del login** (no del tráfico API: los micros validan
   offline contra JWKS cacheado).

## Por qué NO se hace todavía

El sistema actual ya es seguro y estándar en su forma; Keycloak no desbloquea nada de las
fases 1-3 de la tienda. Mientras tanto, las decisiones ya tomadas (issuer + JWKS, roles vía
converter, gateway con re-validación) son compatibles con este futuro: no habrá que
deshacer nada.

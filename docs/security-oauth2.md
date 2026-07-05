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

1. La SPA manda email+contraseña a `POST /auth/login` de user-ms.
2. user-ms valida el hash bcrypt y emite dos JWT firmados **RS256 con su clave privada**:
   access token (15 min; claims `sub`, `email`, `roles`) y refresh token (1 día, claim
   `type: refresh`).
3. La SPA envía el access token en `Authorization: Bearer` a cualquier micro.
4. Cada micro valida la **firma** contra el JWKS público de user-ms
   (`GET /.well-known/jwks.json`) — descarga la clave una vez y la cachea; no llama a
   user-ms por petición.

**Por qué esto ya es "OAuth2 con otra gorra":** al elegir RS256 + JWKS (en vez de secreto
HMAC compartido) adoptamos la forma exacta del estándar — un emisor con clave privada, un
JWKS público, y resource servers que solo validan firma. Keycloak funciona idéntico. La
consecuencia: **la migración casi no toca código de los micros.**

## Cómo sería con Keycloak (objetivo)

- **El login sale de nuestro código.** La SPA redirige a la pantalla de Keycloak con
  **Authorization Code + PKCE** (el flujo correcto para SPAs; implicit está deprecado).
  Keycloak autentica y entrega access/refresh/ID token. El backend nunca ve contraseñas.
- **Micros**: cambian `jwk-set-uri` por `issuer-uri: http://.../realms/arqui`
  (autodescubre el JWKS vía OIDC). Único cambio de código: el converter de roles — Keycloak
  los emite en `realm_access.roles`, no en un claim `roles` plano.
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
| 2 | Micros: `issuer-uri` → Keycloak + converter de roles (`realm_access.roles`) | 1 línea de config + converter por micro |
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

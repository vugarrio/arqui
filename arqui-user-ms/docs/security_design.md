# Arquitectura de Seguridad y Autenticación JWT

Este documento detalla el sistema de seguridad implementado en el microservicio `arqui-user-ms`, basado en **Spring Security 6** y **JSON Web Tokens (JWT)**, respetando los principios de la **Arquitectura Hexagonal**.

> **Evolución futura (sin decidir):** existe un plan de migración a OAuth2/OIDC con Keycloak
> (+ Google federado) en el que user-ms dejaría de emitir tokens y quedaría solo como servicio
> de perfil. El plan transversal vive en [docs/security-oauth2.md](../../docs/security-oauth2.md).

> **Nota API-first:** todos los endpoints de autenticación forman parte del contrato OpenAPI definido en `arqui-user-ms-infrastructure/src/main/resources/openapi/user-api.yaml`. Su implementación vive en `AuthController`, que implementa la interfaz `AuthApi` generada por el plugin.

---

## 1. La Cadena de Filtros (Security Filter Chain)

En los logs de la aplicación es común ver un mensaje similar a:
`Will secure any request with [DisableEncodeUrlFilter, CorsFilter, JwtAuthenticationFilter, ..., AuthorizationFilter]`

Cada componente es una capa de seguridad por la que pasa una petición HTTP antes de llegar a los controladores:

1. **CORS & CSRF**: Gestiona permisos de dominios cruzados. CSRF está deshabilitado (API stateless).
2. **JwtAuthenticationFilter** (personalizado): Intercepta la petición para buscar y validar el access token JWT en `Authorization: Bearer <token>`.
3. **AnonymousAuthenticationFilter**: Si la petición no tiene token, asigna el rol de usuario anónimo.
4. **AuthorizationFilter**: Decide si el usuario tiene permiso para acceder al endpoint según su rol.

---

## 2. Flujo de Autenticación con Refresh Token

El sistema usa un patrón de **doble token** para combinar seguridad y buena experiencia de usuario:

```
┌─────────────┐    POST /auth/login          ┌──────────────────┐
│   Cliente   │ ─────────────────────────►  │    Backend       │
│  (Vue app)  │  { email, password }         │ (AuthController) │
│             │ ◄─────────────────────────── │                  │
│             │  { token, refreshToken }     │                  │
└─────────────┘                              └──────────────────┘
      │
      │  Cada petición normal:
      │  Authorization: Bearer <token>  (access token, 15 min)
      ▼
┌─────────────┐    Cuando token caduca:       ┌──────────────────┐
│   Cliente   │    POST /auth/refresh         │    Backend       │
│             │ ─────────────────────────►   │                  │
│             │  { refreshToken }             │                  │
│             │ ◄─────────────────────────── │                  │
│             │  { token, refreshToken }      │                  │
└─────────────┘  (nuevos tokens)             └──────────────────┘
```

### Duraciones configuradas (`application.yml`)

| Token        | Duración   | Propósito                                     |
|--------------|------------|-----------------------------------------------|
| Access token | 15 minutos | Identificar al usuario en cada petición API   |
| Refresh token| 1 día      | Renovar el access token sin pedir credenciales |

### Diferencia entre los dos tokens

- **Access token**: viaja en el header `Authorization: Bearer` en cada petición. Si es interceptado, caduca en 15 minutos.
- **Refresh token**: se usa **exclusivamente** en `POST /auth/refresh`. Contiene el claim `"type": "refresh"` para distinguirlo del access token. El backend lo valida y rechaza si se intenta usar como access token.

---

## 3. Endpoints de Autenticación

### `POST /auth/register`

Registra un nuevo usuario con **auto-login**: devuelve access token + refresh token listos para usar. El cliente **nunca envía el rol** — el backend asigna `ROLE_USER` automáticamente.

**Request**
```json
{
  "firstName": "Ana",
  "lastName": "García",
  "email": "ana@ejemplo.com",
  "password": "MiPassword1!"
}
```

**Response 201** — usuario creado y sesión iniciada
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

> `address` no es obligatoria en el registro público. Se puede completar posteriormente con `PUT /users/{id}`.

**Payload del access token decodificado**
```json
{
  "sub": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
  "email": "ana@ejemplo.com",
  "roles": ["ROLE_USER"],
  "iat": 1742000000,
  "exp": 1742000900
}
```

**Response 409** — email ya registrado
```json
{
  "status": 409,
  "message": "Email already exists: ana@ejemplo.com",
  "timestamp": "2026-03-19T11:00:00Z"
}
```

**Response 400** — datos inválidos (campos vacíos, email mal formado, password corto)
```json
{
  "status": 400,
  "message": "...",
  "timestamp": "2026-03-19T11:00:00Z"
}
```

#### Flujo interno

```
POST /auth/register
  → CreateUserUseCase.execute()         — crea usuario sin roles
  → AssignRolesUseCase.execute()        — asigna ROLE_USER automáticamente
  → AuthenticateUserUseCase.execute()   — obtiene access token
  → RefreshTokenService.generate()      — genera refresh token
  → 201 { token, refreshToken }
```

> **¿Por qué no un endpoint separado `/users` para el registro?**
> `POST /users` existe para la gestión administrativa (admin crea usuarios con roles específicos). El registro público usa `/auth/register` para dejar claro que es un flujo de autenticación, no de administración, y garantizar que `ROLE_USER` se asigna siempre, sin posibilidad de inyección de rol.

---

### `POST /auth/login`

**Request**
```json
{
  "email": "admin@empresa.com",
  "password": "Admin1234!"
}
```

**Response 200**
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

> `token` es el **access token** (15 min). `refreshToken` es el **refresh token** (1 día).
> Los roles **no** se devuelven como campo JSON. Viajan dentro del JWT en el claim `roles`.

**Payload del access token decodificado**
```json
{
  "sub": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
  "email": "admin@empresa.com",
  "roles": ["ROLE_ADMIN"],
  "iat": 1742000000,
  "exp": 1742000900
}
```

**Payload del refresh token decodificado**
```json
{
  "sub": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
  "email": "admin@empresa.com",
  "roles": ["ROLE_ADMIN"],
  "type": "refresh",
  "iat": 1742000000,
  "exp": 1742086400
}
```

**Response 401** — credenciales inválidas
```json
{
  "status": 401,
  "message": "Invalid email or password",
  "timestamp": "2026-03-19T11:00:00Z"
}
```

---

### `POST /auth/refresh`

Renueva el access token sin necesidad de credenciales. No requiere `Authorization` header.

**Request**
```json
{
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

**Response 200** — nuevos tokens emitidos (el refresh anterior queda descartado)
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

**Response 401** — refresh token inválido, expirado o mal formado
```json
{
  "status": 401,
  "message": "Invalid or expired refresh token: ...",
  "timestamp": "2026-03-19T11:00:00Z"
}
```

---

### `GET /users/me`

Devuelve el perfil del usuario autenticado. El backend extrae el UUID del `sub` del JWT.

**Request** — requiere `Authorization: Bearer <access_token>`

**Response 200**
```json
{
  "id": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
  "firstName": "Admin",
  "lastName": "Sistema",
  "email": "admin@empresa.com",
  "address": { "street": "...", "city": "...", "zipCode": "...", "country": "..." },
  "roles": ["ROLE_ADMIN"]
}
```

---

## 4. Componentes del Sistema de Seguridad

### A. Access Token (JWT de corta duración)

- **Librería**: JJWT 0.12.6
- **Clase**: `JwtTokenAdapter` (Infraestructura) — implementa el port `TokenGenerator`
- **Firma**: **RS256 (asimétrica)**. La clave privada solo la tiene user-ms; la pública se
  publica en `GET /.well-known/jwks.json` para que el resto de micros validen tokens como
  resource servers (`jwk-set-uri`) **sin poder emitirlos**. Desde la fase 6 los micros
  Boot 4 consumen esa validación vía `arqui-security-starter` (converter de roles único +
  `CurrentUser` con la identidad del `sub`); la emisión de user-ms no cambia.
- **Claves**: `RsaKeyProvider` — PEMs por variables `JWT_PRIVATE_KEY_PEM` (PKCS#8) y
  `JWT_PUBLIC_KEY_PEM` (X.509/SPKI); si faltan (local/test) autogenera un par al arrancar
  (los tokens caducan al reiniciar).
- **Expiración**: `jwt.expiration-ms` = 900.000 ms (15 min)

### B. Refresh Token (JWT de larga duración)

- **Clase**: `RefreshTokenService` (Infraestructura) — no expone port al dominio (es un artefacto técnico)
- **Expiración**: `jwt.refresh-expiration-ms` = 86.400.000 ms (1 día)
- **Identificación**: claim `"type": "refresh"` — el backend lo valida y rechaza si falta
- **Firma**: misma clave privada RSA que el access token

### C. Endpoint JWKS (federación de validación)

- **Clase**: `JwksController` — `GET /.well-known/jwks.json` (público, formato RFC 7517)
- Endpoint técnico de infraestructura (como actuator): fuera del contrato OpenAPI de negocio.
- Consumidores: catalog-ms y notification-ms (y futuros product-ms/order-ms) vía
  `spring.security.oauth2.resourceserver.jwt.jwk-set-uri: http://localhost:8081/.well-known/jwks.json`

### D. Gestión de Roles (RBAC)

- **Roles**: `ROLE_USER`, `ROLE_ADMIN`
- **Relación**: muchos a muchos entre Usuario y Rol
- **Endpoints públicos**:
  - `POST /auth/login`
  - `POST /auth/register` ← registro público con auto-login
  - `POST /auth/refresh`
  - `POST /users` ← creación administrativa (admin)
  - `GET /.well-known/jwks.json` ← clave pública para los demás micros
  - `/actuator/**`
- **Endpoints protegidos**: todo lo demás requiere access token válido

---

## 5. Integración en Arquitectura Hexagonal

La seguridad no contamina el dominio ni la capa de aplicación:

| Capa | Componente | Responsabilidad |
|------|------------|-----------------|
| **Dominio** | `User` / `Role` | Modelos de datos puros. Sin dependencias de framework. |
| **Aplicación** | `TokenGenerator` (Port out) | Interfaz para generar access tokens. |
| **Aplicación** | `PasswordEncoderPort` (Port out) | Interfaz para hashear passwords. |
| **Infraestructura** | `SecurityConfig` | Configuración técnica de Spring Security. |
| **Infraestructura** | `JwtTokenAdapter` | Genera y parsea access tokens (implementa `TokenGenerator`). |
| **Infraestructura** | `RefreshTokenService` | Genera y valida refresh tokens. Artefacto técnico sin port. |
| **Infraestructura** | `JwtAuthenticationFilter` | Valida el access token en cada petición. |
| **Infraestructura** | `BcryptPasswordEncoderAdapter` | Implementación real de BCrypt. |

---

## 6. Cómo gestiona la autenticación el frontend (Vue 3)

La lógica está en `arqui-web/src/shared/`:

```
Registro exitoso (POST /auth/register)
  → devuelve { token, refreshToken } — igual que login
  → guarda ambos en localStorage
  → llama a GET /users/me para cargar el perfil
  → arranca timer de sesión (cada 1 seg)
  → usuario queda autenticado con ROLE_USER

Login exitoso (POST /auth/login)
  → guarda token y refreshToken en localStorage
  → llama a GET /users/me para cargar el perfil
  → arranca un timer (cada 1 seg)

Timer detecta token a punto de expirar (< 5 min)
  → activa sessionWarning en el store Pinia
  → la UI puede mostrar aviso al usuario

Token ya expirado o petición devuelve 401
  → interceptor de Axios llama a POST /auth/refresh automáticamente
  → si tiene éxito: reintenta la petición original con el nuevo token
  → si falla: logout + guarda URL actual en sessionStorage para redirigir tras el login
```

### Componentes implicados

| Archivo | Responsabilidad |
|---------|----------------|
| `stores/auth.ts` | Estado global: token, user, sessionSecondsLeft, sessionWarning |
| `services/auth.service.ts` | Llamadas HTTP: login, register, refresh, getMe |
| `services/api.ts` | Interceptor Axios: inyecta Bearer token, maneja 401 → refresh silencioso |
| `components/RegisterForm.vue` | Formulario: firstName, lastName, email, password |
| `components/LoginForm.vue` | Formulario: email, password |

---

## 8. Inicialización de Datos

Script: `arqui-user-ms-infrastructure/src/main/resources/data-postgres.sql`

Se ejecuta al arrancar con `spring.sql.init.mode=always`. Inserta:

| Usuario | Contraseña | Rol |
|---------|-----------|-----|
| `admin@empresa.com` | `Admin1234!` | `ROLE_ADMIN` |
| `user@empresa.com` | `User1234!` | `ROLE_USER` |

---

## 9. Pruebas con Postman

Colección: `docs/postman/arqui-user-ms.postman_collection.json`

**Flujo recomendado — como administrador:**
1. Selecciona el environment `arqui-user-ms - Local`
2. Ejecuta **Auth / Login admin seed** → obtiene `{{jwt_token}}` y `{{refresh_token}}`
3. Ejecuta **Auth / Refresh Token** → verifica renovación silenciosa
4. Ejecuta **Users / Obtener perfil propio (GET /users/me)**
5. El resto de requests usan `{{jwt_token}}` automáticamente

**Flujo recomendado — registro de nuevo usuario:**
1. Ejecuta **Auth / Registro de nuevo usuario** → genera email único, obtiene tokens con ROLE_USER, guarda en `{{created_user_token}}`
2. Ejecuta **Auth / Registro con email duplicado (409)** → verifica que el mismo email es rechazado
3. Ejecuta **Auth / Login usuario creado** → verifica que puede hacer login con credenciales recién creadas

**Carpetas de la colección:**

| Carpeta | Descripción |
|---------|-------------|
| 🔐 Auth | login, register, refresh y sus casos de error |
| 👤 Users | CRUD de usuarios, asignación de roles, perfil propio |
| 🛡️ Seguridad | Tests de acceso sin token, con token inválido, endpoints públicos |
| ❤️ Health & Info | Actuator, Swagger UI, OpenAPI spec |

# arqui-notification-ms

Microservicio de notificaciones multicanal (email, SMS y web en tiempo real vía SSE) con
arquitectura hexagonal (Ports & Adapters) y estructura multi-módulo Maven.

Tiene **dos puertas de entrada**: la API REST y el consumer de `arqui.order.events` (fase 3),
que envía el email de confirmación de compra cuando order-ms publica `OrderPaid`.

Contexto interno para agentes y navegación por `docs/`: [AGENTS.md](AGENTS.md).

## Stack técnico

| Elemento | Versión |
|---|---|
| Java | 25 |
| Spring Boot | 4.1.0 |
| Spring Kafka | BOM |
| Spring Data JDBC | BOM |
| Spring Security (resource server JWT) | BOM |
| Liquibase | BOM |
| PostgreSQL | BOM |
| Jackson 3 (`tools.jackson`) | BOM |
| MapStruct | 1.6.3 |
| OpenAPI Generator | 7.21.0 |
| Lombok | 1.18.44 |

Versiones declaradas en el [pom.xml](pom.xml) raíz. Virtual Threads habilitados
(`spring.threads.virtual.enabled`): servicio I/O-bound con modelo imperativo, sin WebFlux.

---

## Estructura de módulos

```
arqui-notification-ms/                                 ← Parent POM (sin código)
├── arqui-notification-ms-domain/                      ← Java puro. Cero dependencias de framework
├── arqui-notification-ms-application/                 ← Puertos + casos de uso
├── arqui-notification-ms-infrastructure/              ← Agregador de adapters
│   ├── -infrastructure-rest/                          ← Controller REST + OpenAPI generado + SSE
│   ├── -infrastructure-persistence-jdbc/              ← Spring Data JDBC
│   ├── -infrastructure-channels/                      ← Adapters: Email, SMS, Web SSE
│   └── -infrastructure-messaging/                     ← Consumer Kafka + adapter REST a user-ms
└── arqui-notification-ms-bootstrap/                   ← @SpringBootApplication + config + Liquibase
```

Dirección de dependencias (el compilador actúa como policía de la arquitectura):

```
domain  ←  application  ←  infrastructure-*  ←  bootstrap
```

---

## Dominio

### Aggregate Root: `Notification`

```
Notification
├── NotificationId          record (Value Object) — wraps UUID
├── UserId                  record (Value Object) — wraps UUID
├── NotificationChannel     sealed interface — Email | Sms | Web
├── NotificationStatus      sealed interface — Pending | Sent | Failed | Read
├── NotificationPriority    enum — CRITICAL | HIGH | NORMAL | LOW
├── NotificationContent     record — (subject, body)
├── RecipientContact        record — email / teléfono / userId según canal
├── createdAt               Instant
├── sentAt                  Instant (nullable)
└── readAt                  Instant (nullable, solo canal WEB)
```

Transiciones: `create()` deja la notificación en `Pending`; `markAsSent()`, `markAsFailed(reason)`
y `markAsRead()` (solo canal WEB) validan el estado de origen y lanzan
`InvalidNotificationStateException` si la transición es ilegal.

### Sealed interfaces

```java
public sealed interface NotificationChannel
        permits NotificationChannel.Email, NotificationChannel.Sms, NotificationChannel.Web {

    record Email(String address) implements NotificationChannel {}
    record Sms(String phone)     implements NotificationChannel {}
    record Web(String userId)    implements NotificationChannel {}
}

public sealed interface NotificationStatus
        permits NotificationStatus.Pending, NotificationStatus.Sent,
                NotificationStatus.Failed, NotificationStatus.Read {

    record Pending()             implements NotificationStatus {}
    record Sent(Instant at)      implements NotificationStatus {}
    record Failed(String reason) implements NotificationStatus {}
    record Read(Instant at)      implements NotificationStatus {}
}
```

### Domain Events

| Evento | Cuándo |
|---|---|
| `NotificationSentEvent` | Notificación enviada con éxito |
| `NotificationFailedEvent` | Fallo en el envío |
| `NotificationReadEvent` | Notificación web marcada como leída |

> Son eventos **internos del dominio**: hoy no se publican a Kafka. El micro es consumidor
> del bus, no productor (salvo la DLQ de su propio consumer).

---

## Casos de uso

Package: `es.ugarrio.arqui.notification.usecase`

| Puerto IN (interfaz) | Implementación | Descripción |
|---|---|---|
| `SendNotificationUseCase` | `SendNotificationUseCaseImpl` | Enviar una notificación |
| `SendBulkNotificationUseCase` | `SendBulkNotificationUseCaseImpl` | Envío masivo |
| `GetNotificationUseCase` | `GetNotificationUseCaseImpl` | Obtener por ID |
| `ListNotificationsUseCase` | `ListNotificationsUseCaseImpl` | Listar con filtros y paginación |
| `MarkNotificationAsReadUseCase` | `MarkNotificationAsReadUseCaseImpl` | Marcar como leída (canal WEB) |
| `ProcessOrderPaidUseCase` | `ProcessOrderPaidUseCaseImpl` | Fase 3: email de confirmación al pagarse un pedido; fase 5: además push web best-effort |
| `ProcessOrderStatusUseCase` | `ProcessOrderStatusUseCaseImpl` | Fase 5: `OrderShipped`/`OrderDelivered` → push web (sin email) |

## Puertos OUT

Package: `es.ugarrio.arqui.notification.output`

**Persistencia:**
- `SaveNotificationOutPort` — persistir/actualizar una notificación
- `FindNotificationOutPort` — buscar por ID o por userId con filtros
- `ProcessedEventOutPort` — idempotencia del consumer (dedupe por `eventId`)

**Canales:**
- `EmailSenderOutPort` — envío por email
- `SmsSenderOutPort` — envío por SMS
- `WebNotificationOutPort` — push SSE al cliente web conectado
- `SseEmitterRegistryPort` — registro de conexiones SSE activas

**Integración:**
- `UserDirectoryOutPort` — resuelve `userId → email` contra user-ms (el evento no lleva PII)

---

## Fase 3 — Consumo de `OrderPaid`

Cuando order-ms publica `OrderPaid` en `arqui.order.events`, este micro envía el email de
confirmación de compra, con desglose de IVA, cupón (si lo hay) y enlaces de descarga de las
líneas digitales.

```
order-ms ──OrderPaid──> [arqui.order.events]
                              │
                              ▼
                    OrderEventsConsumer            (infrastructure-messaging)
                              │  OrderPaidEnvelope.parse() — Jackson 3, parseo manual
                              │  · eventType != OrderPaid  → ack, se ignora (p. ej. OrderExpired)
                              │  · schemaVersion ∉ {1,2}   → excepción → DLQ
                              ▼
                    ProcessOrderPaidUseCase        (application)
                              │
                              ├─ 1. ¿alreadyProcessed(eventId)? ──sí──> DUPLICATE (no-op)
                              ├─ 2. UserDirectoryOutPort.emailOf(userId)
                              │       └─ vacío → RECIPIENT_UNKNOWN (se marca procesado)
                              ├─ 3. OrderPaidEmailComposer.compose(command)
                              ├─ 4. SendNotificationUseCase.send(...)  → canal Email
                              │       └─ FAILED → excepción SIN marcar → reintento/DLQ
                              └─ 5. markProcessed(eventId) → PROCESSED
```

**Decisiones que sostienen este flujo:**

- **Contrato como Published Language**: el envelope se parsea a mano contra el JSON Schema de
  order-ms (`arqui-order-ms/contracts/order-paid.v1|v2.schema.json`), no por binding a records.
  El consumer es **bilingüe**: acepta v1 y v2 (v2 añade el bloque opcional `discount`).
- **Idempotencia por `eventId`** en la tabla `processed_events`: el relay entrega at-least-once,
  pero el cliente recibe exactamente un email por pedido.
- **Sin PII en el bus**: el evento trae `userId`, no el email. El destinatario se resuelve contra
  user-ms con una cuenta de servicio (interina hasta OAuth2/fase 5).
- **Errores**: `DefaultErrorHandler` con backoff de 5 reintentos × 2 s y DLQ
  `arqui.notification.dlq.order-events`. Reprocesar la DLQ reenvía el email — el evento nunca se
  pierde. Payload malformado o versión no soportada no se reintentan: van directos a la DLQ.

Análisis y diseño: [docs/analysis-fase3-order-paid.md](docs/analysis-fase3-order-paid.md) ·
[docs/design-fase3-order-paid.md](docs/design-fase3-order-paid.md)

---

## API REST

Base path: `${API_BASE_PATH}` (vacío en perfil `local`; el gateway enruta `/api/v1` en cloud)
Swagger UI: `http://localhost:8082/swagger-ui.html`

Contrato OpenAPI: [notification-api.yaml](arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-rest/src/main/resources/openapi/notification-api.yaml)

### Endpoints

| Método | Path | Descripción | Código éxito |
|---|---|---|---|
| `POST` | `/notifications` | Enviar notificación | `201` |
| `POST` | `/notifications/bulk` | Envío masivo | `201` |
| `GET` | `/notifications/{id}` | Obtener por ID | `200` |
| `GET` | `/notifications` | Listar con filtros | `200` |
| `PATCH` | `/notifications/{id}/read` | Marcar como leída | `200` |
| `GET` | `/notifications/stream` | Conexión SSE (web push) | `200 text/event-stream` |

### Filtros disponibles en `GET /notifications`

| Parámetro | Tipo | Descripción |
|---|---|---|
| `userId` | UUID | Filtrar por usuario |
| `channel` | `EMAIL\|SMS\|WEB` | Filtrar por canal |
| `status` | `PENDING\|SENT\|FAILED\|READ` | Filtrar por estado |
| `page` | int (default 0) | Página |
| `size` | int (default 20) | Tamaño de página |

### Modelos principales

```yaml
SendNotificationRequest:
  userId:           string (UUID, requerido)
  channel:          EMAIL | SMS | WEB
  priority:         CRITICAL | HIGH | NORMAL | LOW
  subject:          string (opcional)
  body:             string (requerido)
  recipientContact: string — email / teléfono / userId según canal

NotificationResponse:
  id:        string (UUID)
  userId:    string (UUID)
  channel:   string
  status:    string
  priority:  string
  subject:   string
  body:      string
  createdAt: datetime
  sentAt:    datetime (nullable)
  readAt:    datetime (nullable)

ErrorResponse:
  code:     string
  message:  string
  details:  array[string]
  traceId:  string
```

---

## Seguridad

Resource server JWT vía **`arqui-security-starter`** (fase 6 — antes había un `SecurityConfig`
local, borrado por idéntico al chain por defecto del starter): valida los tokens RS256 emitidos
por user-ms contra su JWKS. No puede emitirlos — la clave privada vive solo en user-ms. El
decoder descarga el JWKS de forma lazy y lo cachea, así que notification-ms arranca aunque
user-ms esté caído. Ver [arqui-platform/README.md](../arqui-platform/README.md).

| Ruta | Acceso |
|---|---|
| `/actuator/**` | público |
| `/swagger-ui/**`, `/v3/api-docs/**` | público |
| `POST /notifications`, `/notifications/bulk` | **ROLE_ADMIN** (`@PreAuthorize`) |
| `GET`/`stream`/`markAsRead` | **JWT** — ROLE_USER solo sobre su propia identidad (el `sub`) |

Sesiones `STATELESS`, CSRF deshabilitado. El claim `roles` de user-ms ya trae el prefijo `ROLE_`.
**Identidad desde el `sub` del token** (`CurrentUser`, fase 6): `x-user-id` ya NO es entrada —
el emitter del stream se registra con el `sub` validado, no con la cabecera.

> Los `curl` de la sección de pruebas necesitan `-H "Authorization: Bearer <token>"`.
> Obtén el token con el login de user-ms (`:8081`).

---

## Persistencia

### Tabla `notifications`

```sql
CREATE TABLE notifications (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID NOT NULL,
    channel      VARCHAR(10) NOT NULL,   -- EMAIL | SMS | WEB
    status       VARCHAR(10) NOT NULL,   -- PENDING | SENT | FAILED | READ
    priority     VARCHAR(10) NOT NULL,
    subject      VARCHAR(255),
    body         TEXT NOT NULL,
    recipient    VARCHAR(320),           -- email / teléfono / userId según canal
    created_at   TIMESTAMP NOT NULL,
    sent_at      TIMESTAMP,
    read_at      TIMESTAMP
);
```

Índices: `user_id`, `status`, `(user_id, channel)`, `created_at DESC`.

### Tabla `processed_events` (fase 3)

```sql
CREATE TABLE processed_events (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMP NOT NULL DEFAULT now()
);
```

### Esquema: Liquibase en todos los perfiles

| Perfil | Mecanismo |
|---|---|
| todos | Liquibase: [changelog-0001](arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-persistence-jdbc/src/main/resources/db/changelogs/changelog-0001.xml) (notifications + 4 índices) + [changelog-0002](arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-persistence-jdbc/src/main/resources/db/changelogs/changelog-0002.xml) (processed_events), agregados por [db.changelog-master.xml](arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-persistence-jdbc/src/main/resources/db/db.changelog-master.xml) |

> **Resuelto el 2026-08-10.** Antes había **dos** mecanismos: `sql.init` con `db/schema.sql` en
> local y Liquibase en cloud, con el esquema duplicado en los dos sitios. La causa real era que
> el micro declaraba `liquibase-core` sin `spring-boot-liquibase`, así que en Boot 4 la
> autoconfiguración no estaba y **Liquibase no llegaba a ejecutarse nunca** — el `sql.init` era
> el parche que lo tapaba en local. Al pasar a `spring-boot-starter-liquibase` en
> `-persistence-jdbc`, Liquibase corre en todos los perfiles y `db/schema.sql` se eliminó.
> Convención en
> [hexagonal-microservices-conventions.md §9.2](../docs/hexagonal-microservices-conventions.md#92-migraciones-el-esquema-es-del-adaptador-la-activación-es-de-bootstrap).

---

## Sistema de notificaciones WEB (SSE)

**Tecnología: Server-Sent Events (SSE)**

Razón: unidireccional servidor→cliente, soportado nativamente por Spring (`SseEmitter`), sin el
overhead de WebSocket (bidireccional innecesario para push de notificaciones).

### Flujo completo (fase 5)

```
1. Usuario se autentica → obtiene JWT (arqui-user-ms)
2. Cliente (React, fetch-event-source) abre GET /api/notifications/stream por el
   gateway con Authorization; el micro deriva la identidad del sub del JWT
   validado (x-user-id queda solo como traza del gateway, fase 6)
3. El controller registra el SseEmitter en LocalSseEmitterRegistry (timeout 0;
   el heartbeat retira conexiones muertas) y empuja el catch-up: las WEB no
   leídas (SENT) más recientes, SIEMPRE por el registro local
4. Cuando un evento de pedido genera una notificación WEB (OrderPaid best-effort,
   OrderShipped/OrderDelivered):
   a. Se persiste en Postgres ANTES de publicar (durabilidad)
   b. Con fanout=redis: PUBLISH al canal web-notifications; TODOS los pods lo
      reciben y entrega el que tenga la conexión (RedisWebNotificationListener)
      Con fanout=local: entrega directa del pod (WebSseNotificationOutAdapter)
5. Cliente desconecta → el emitter se retira del registro por identidad
   (el callback tardío de una conexión reemplazada no borra la nueva)
```

### Registro local + fanout multi-pod (implementado en fase 5)

```java
// infrastructure-channels — LocalSseEmitterRegistry (conexiones de ESTE pod)
Map<String, SseEmitter> activeEmitters = new ConcurrentHashMap<>();
```

> ✅ **Multi-pod resuelto (fase 5).** Diseño completo con diagramas:
> [docs/sse-multipod-fanout.md](docs/sse-multipod-fanout.md). Fanout conmutable con
> `notification.web.fanout=redis|local` (default `redis`): Redis Pub/Sub difunde
> entre pods (broadcast efímero, NO cola), Postgres pone la durabilidad y el
> catch-up de no leídas repone lo perdido al reconectar. La ingesta Kafka
> `notifications.inbound` (§4 del doc) sigue siendo futura.

---

## Canales de envío

| Canal | Adapter | Implementación |
|---|---|---|
| Email | `EmailOutAdapter` | `JavaMailSender` (Spring Mail) |
| SMS | `SmsOutAdapter` | Stub (log) — punto de extensión para Twilio |
| Web | `WebSseNotificationOutAdapter` | `SseEmitter` registry in-memory |

---

## Observabilidad

Las tres señales por OTLP hacia el stack LGTM (ver [../docs/observability.md](../docs/observability.md)).
**Apagadas en `application.yml`** — si se exporta y a dónde es cosa del entorno; el perfil `local`
las enciende contra el contenedor `lgtm` del compose (Grafana en `http://localhost:3000`).

| Señal | Endpoint local |
|---|---|
| Métricas | `localhost:4318` (default) |
| Trazas | `http://localhost:4318/v1/traces` — sampling 1.0 en local |
| Logs | `http://localhost:4318/v1/logs` |

Observación de Kafka activada (`listener`/`template`): **no es cosmética aquí** — todo el trabajo
del micro entra por Kafka y sin span no hay traza del flujo ni `traceId` en los logs de negocio.

Correlación en el MDC vía baggage: `x-user-id` (la pone el gateway desde el JWT validado) y
`x-external-request-id` (la pone el cliente).

Actuator expuesto: `health`, `info`, `metrics`, `env`, `loggers`.

---

## Configuración

### Variables de entorno

| Variable | Default | Descripción |
|---|---|---|
| `SERVER_PORT` | `8082` | Puerto del servidor |
| `API_BASE_PATH` | `/` (vacío en `local`) | Context path base |
| `SPRING_PROFILES_ACTIVE` | `local` | Perfil activo |
| `BD_URL` / `BD_USER` / `BD_PD` | — (perfil `cloud`) | Conexión JDBC |
| `HIKARI_MAX_POOL_SIZE` | `10` | Tamaño máximo del pool |
| `HIKARI_MIN_IDLE` | `2` | Conexiones idle mínimas |
| `HIKARI_CONN_TIMEOUT` | `30000` | Timeout de conexión (ms) |
| `LIQUIBASE_CONTEXTS` | `cloud` | Contextos de Liquibase: filtra las semillas de desarrollo |
| `KAFKA_BROKERS` | `localhost:9092` | Brokers de Kafka |
| `JWT_JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | JWKS de user-ms |
| `USER_MS_URL` | `http://localhost:8081` | Base URL de user-ms (directo, no por gateway) |
| `SVC_NOTIFICATION_EMAIL` | `svc-notification@empresa.com` | Cuenta de servicio para user-ms |
| `SVC_NOTIFICATION_PASSWORD` | `Admin1234!` | Credencial de la cuenta de servicio (dev) |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` | Servidor SMTP |
| `MAIL_USER` / `MAIL_PD` | _(vacío)_ | Credenciales SMTP |
| `MAIL_SMTP_AUTH` | `false` | Auth SMTP |
| `MAIL_SMTP_STARTTLS` | `false` | STARTTLS |

### Propiedades del micro

| Propiedad | Default | Descripción |
|---|---|---|
| `notification.order-events.topic` | `arqui.order.events` | Topic de entrada |
| `notification.order-events.group` | `notification-ms` | Consumer group |
| `notification.order-events.dlq` | `arqui.notification.dlq.order-events` | DLQ del consumer |
| `notification.user-directory.base-url` | `${USER_MS_URL}` | Resolución del destinatario |

### Ficheros de configuración

- [application.yml](arqui-notification-ms-bootstrap/src/main/resources/application.yml) — base (telemetría apagada, sin URLs ni credenciales)
- [application-local.yml](arqui-notification-ms-bootstrap/src/main/resources/application-local.yml) — Postgres local, Mailpit, LGTM, Liquibase off
- [application-cloud.yml](arqui-notification-ms-bootstrap/src/main/resources/application-cloud.yml) — despliegue

---

## Arranque local

### 1. Infraestructura (docker-compose del monorepo)

Levanta Postgres, Kafka, Mailpit y el stack LGTM:

```bash
cd ../docker
docker compose up -d postgres kafka mailpit lgtm
```

| Servicio | URL |
|---|---|
| Mailpit (bandeja SMTP) | http://localhost:8025 |
| Kafka UI | http://localhost:8090 |
| Grafana (LGTM) | http://localhost:3000 |

El consumer necesita además **user-ms** (`:8081`) arriba para resolver el destinatario, y
**order-ms** para producir `OrderPaid`.

### 2. Compilar

```bash
cd arqui-notification-ms
mvn clean install
```

### 3. Ejecutar

```bash
mvn spring-boot:run -pl arqui-notification-ms-bootstrap
```

### 4. Verificar

```bash
# Swagger UI
open http://localhost:8082/swagger-ui.html

# Health check (público)
curl http://localhost:8082/actuator/health
```

---

## Pruebas de los endpoints

Todos los endpoints de `/notifications` exigen JWT. Obtén uno de user-ms y expórtalo:

```bash
TOKEN=$(curl -s -X POST http://localhost:8081/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@empresa.com","password":"Admin1234!"}' | jq -r .token)
```

### Enviar notificación email

```bash
curl -X POST http://localhost:8082/notifications \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "userId": "550e8400-e29b-41d4-a716-446655440000",
    "channel": "EMAIL",
    "priority": "HIGH",
    "subject": "Bienvenido",
    "body": "Tu cuenta ha sido activada.",
    "recipientContact": "usuario@ejemplo.com"
  }'
```

El correo aparece en Mailpit: http://localhost:8025

### Enviar notificación web (push SSE)

Terminal 1 — abrir conexión SSE (la identidad sale del `sub` del token; nada de `X-User-Id`):
```bash
curl -N \
  -H "Authorization: Bearer $TOKEN" \
  http://localhost:8082/notifications/stream
```

Terminal 2 — enviar notificación (requiere un token con **ROLE_ADMIN**, fase 6):
```bash
curl -X POST http://localhost:8082/notifications \
  -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "userId": "550e8400-e29b-41d4-a716-446655440000",
    "channel": "WEB",
    "priority": "NORMAL",
    "body": "Tienes un nuevo mensaje.",
    "recipientContact": "550e8400-e29b-41d4-a716-446655440000"
  }'
```

### Listar notificaciones de un usuario

```bash
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8082/notifications?userId=550e8400-e29b-41d4-a716-446655440000&page=0&size=10"
```

### Marcar como leída

```bash
curl -X PATCH -H "Authorization: Bearer $TOKEN" \
  http://localhost:8082/notifications/{id}/read
```

### Probar el flujo de fase 3

Completa una compra en order-ms hasta el pago: `OrderPaid` viaja por `arqui.order.events` y el
email de confirmación aparece en Mailpit. Estrategia y detalle de tests: [docs/testing.md](docs/testing.md).

---

## Decisiones de arquitectura

| Decisión | Alternativa descartada | Razón |
|---|---|---|
| SSE para web push | WebSocket | SSE es unidireccional y suficiente; WebSocket añade complejidad innecesaria |
| Spring Data JDBC | Spring Data JPA | Sin sesión de persistencia, sin lazy loading, más predecible |
| Módulo separado para canales | Incluir en persistence | Email/SMS/SSE tienen dependencias radicalmente distintas a JDBC |
| SMS como stub | Integrar Twilio directamente | Mantiene el dominio desacoplado; Twilio es un detalle de infraestructura |
| Virtual Threads habilitados | WebFlux reactivo | Servicio I/O-bound; Virtual Threads permiten modelo imperativo sin overhead |
| `WebSseNotificationOutAdapter` implementa 2 puertos | Dos adapters distintos | Evita que `-rest` dependa de `-channels` |
| Parseo manual del envelope (`JsonMapper`) | Binding automático a records | El contrato es el Published Language de order-ms; el parseo explícito hace visible la ruptura de contrato |
| Consumer bilingüe v1 + v2 | Migrar el topic a v2 | El topic arranca en `earliest`: los eventos v1 históricos siguen siendo válidos |
| Resolver el email contra user-ms | Meter el email en el evento | Sin PII en el bus |
| Idempotencia en `processed_events` | Confiar en el orden de Kafka | El relay entrega at-least-once: exactamente un email por pedido |

Decisiones vigentes con su contexto completo: [docs/decisions.md](docs/decisions.md).

# arqui-notification-ms

Microservicio de gestión y envío de notificaciones multicanal con arquitectura hexagonal (Ports & Adapters) y estructura multi-módulo Maven.

## Stack técnico

| Elemento | Versión objetivo | Versión entorno local |
|---|---|---|
| Java | 25 | 21 |
| Spring Boot | 4.0.1 | 3.5.11 |
| MapStruct | 1.5.5.Final | 1.5.5.Final |
| OpenAPI Generator | 7.17.0 | 7.10.0 |
| Spring Data JDBC | BOM | BOM |
| Liquibase | BOM | BOM |
| PostgreSQL | BOM | BOM |
| Lombok | 1.18.42 | 1.18.42 |

> Para actualizar al stack objetivo basta con cambiar `java.version`, `maven.compiler.release` y `spring-boot.version` en el [pom.xml](pom.xml) raíz.

---

## Estructura de módulos

```
arqui-notification-ms/                                    ← Parent POM (sin código)
├── arqui-notification-ms-domain/                         ← Java puro. Cero dependencias de framework
├── arqui-notification-ms-application/                    ← Puertos + casos de uso
├── arqui-notification-ms-infra-input-rest/               ← Controller REST + contrato OpenAPI generado
├── arqui-notification-ms-infra-output-persistence/       ← Spring Data JDBC + Liquibase
├── arqui-notification-ms-infra-output-channels/          ← Adapters: Email, SMS, Web SSE
└── arqui-notification-ms-boot/                           ← @SpringBootApplication + configuración
```

Dirección de dependencias (el compilador actúa como policía de la arquitectura):

```
domain  ←  application  ←  infra-adapters  ←  boot
```

---

## Dominio

### Aggregate Root: `Notification`

```
Notification
├── NotificationId          record (Value Object) — wraps UUID
├── UserId                  record (Value Object) — wraps UUID
├── NotificationChannel     sealed interface — EMAIL | SMS | WEB
├── NotificationStatus      sealed interface — PENDING | SENT | FAILED | READ
├── NotificationPriority    enum — CRITICAL | HIGH | NORMAL | LOW
├── NotificationContent     record — (subject, body)
├── RecipientContact        record — email / teléfono / userId según canal
├── createdAt               Instant
├── sentAt                  Instant (nullable)
└── readAt                  Instant (nullable, solo canal WEB)
```

### Sealed classes (Java 25)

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

---

## Casos de uso

Package: `com.empresa.notification.usecase`

| Puerto IN (interfaz) | Implementación | Descripción |
|---|---|---|
| `SendNotificationUseCase` | `SendNotificationUseCaseImpl` | Enviar una notificación |
| `SendBulkNotificationUseCase` | `SendBulkNotificationUseCaseImpl` | Envío masivo |
| `GetNotificationUseCase` | `GetNotificationUseCaseImpl` | Obtener por ID |
| `ListNotificationsUseCase` | `ListNotificationsUseCaseImpl` | Listar con filtros y paginación |
| `MarkNotificationAsReadUseCase` | `MarkNotificationAsReadUseCaseImpl` | Marcar como leída (canal WEB) |

## Puertos OUT

Package: `com.empresa.notification.output`

**Persistencia:**
- `SaveNotificationOutPort` — persistir/actualizar una notificación
- `FindNotificationOutPort` — buscar por ID o por userId con filtros

**Canales:**
- `EmailSenderOutPort` — envío por email
- `SmsSenderOutPort` — envío por SMS
- `WebNotificationOutPort` — push SSE al cliente web conectado
- `SseEmitterRegistryPort` — registro de conexiones SSE activas

---

## API REST

Base path: `/api/v1`
Swagger UI: `http://localhost:8082/api/v1/swagger-ui.html`

Contrato OpenAPI 3.1: [notification-api.yaml](arqui-notification-ms-infra-input-rest/src/main/resources/openapi/notification-api.yaml)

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

## Sistema de notificaciones WEB (SSE)

**Tecnología: Server-Sent Events (SSE)**

Razón: unidireccional servidor→cliente, soportado nativamente por Spring (`SseEmitter`), sin el overhead de WebSocket (bidireccional innecesario para push de notificaciones).

### Flujo completo

```
1. Usuario se autentica → obtiene JWT (arqui-user-ms)
2. Cliente abre conexión:
   GET /api/v1/notifications/stream
   Header: X-User-Id: <userId>
3. SseController registra el SseEmitter en WebSseNotificationOutAdapter
4. Cuando llega POST /notifications con channel=WEB:
   a. SendNotificationUseCase llama a WebNotificationOutPort
   b. Si el usuario está conectado → push SSE inmediato
   c. La notificación se persiste en BD siempre (disponible para consulta posterior)
5. Cliente desconecta → emitter se elimina del registro
```

### Registro in-memory de conexiones activas

```java
// infra-output-channels — WebSseNotificationOutAdapter
Map<String, SseEmitter> activeEmitters = new ConcurrentHashMap<>();
```

> ⚠️ **Limitación conocida (multi-pod) — propuesta pendiente de implementar.**
> Este registro vive en memoria de **un** pod. En despliegue con varias réplicas,
> si el envío lo procesa un pod distinto al que tiene la conexión SSE del usuario,
> la notificación no se entrega en tiempo real (bug silencioso).
>
> Solución diseñada (aún **no implementada**): [docs/sse-multipod-fanout.md](docs/sse-multipod-fanout.md)
> — fanout entre pods con **Redis Pub/Sub**, ingesta dual **REST + Kafka** y
> **replay desde Postgres** (no leídas al reconectar). Sin tocar dominio ni casos
> de uso. Incluye diagramas Mermaid de punta a punta.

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

CREATE INDEX idx_notifications_user_id ON notifications(user_id);
CREATE INDEX idx_notifications_status  ON notifications(status);
```

Migración Liquibase: [changelog-0001.xml](arqui-notification-ms-infra-output-persistence/src/main/resources/db/changelogs/changelog-0001.xml)

---

## Canales de envío

| Canal | Adapter | Implementación |
|---|---|---|
| Email | `EmailOutAdapter` | `JavaMailSender` (Spring Mail) |
| SMS | `SmsOutAdapter` | Stub (log) — punto de extensión para Twilio |
| Web | `WebSseNotificationOutAdapter` | `SseEmitter` registry in-memory |

---

## Configuración

### Variables de entorno

| Variable | Default | Descripción |
|---|---|---|
| `SERVER_PORT` | `8082` | Puerto del servidor |
| `API_BASE_PATH` | `/api/v1` | Context path base |
| `BD_URL` | `jdbc:postgresql://localhost:5432/notifications` | URL JDBC |
| `BD_USER` | `postgres` | Usuario BD |
| `BD_PD` | `postgres` | Contraseña BD |
| `MAIL_HOST` | `localhost` | Servidor SMTP |
| `MAIL_PORT` | `1025` | Puerto SMTP |
| `MAIL_USER` | _(vacío)_ | Usuario SMTP |
| `MAIL_PD` | _(vacío)_ | Contraseña SMTP |
| `SPRING_PROFILES_ACTIVE` | `local` | Perfil activo |

### Ficheros de configuración

- [application.yml](arqui-notification-ms-boot/src/main/resources/application.yml) — configuración base
- [application-local.yml](arqui-notification-ms-boot/src/main/resources/application-local.yml) — overrides locales

---

## Arranque local

### 1. Base de datos PostgreSQL

```bash
docker run -d \
  --name notifications-db \
  -p 5432:5432 \
  -e POSTGRES_DB=notifications \
  -e POSTGRES_USER=postgres \
  -e POSTGRES_PASSWORD=postgres \
  postgres:15
```

### 2. Compilar

```bash
cd arqui-notification-ms
mvn clean install
```

### 3. Ejecutar

```bash
mvn spring-boot:run -pl arqui-notification-ms-boot
```

### 4. Verificar

```bash
# Swagger UI
open http://localhost:8082/api/v1/swagger-ui.html

# Health check
curl http://localhost:8082/api/v1/actuator/health
```

---

## Pruebas de los endpoints

### Enviar notificación email

```bash
curl -X POST http://localhost:8082/api/v1/notifications \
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

### Enviar notificación web (push SSE)

Terminal 1 — abrir conexión SSE:
```bash
curl -N \
  -H "X-User-Id: 550e8400-e29b-41d4-a716-446655440000" \
  http://localhost:8082/api/v1/notifications/stream
```

Terminal 2 — enviar notificación:
```bash
curl -X POST http://localhost:8082/api/v1/notifications \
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
curl "http://localhost:8082/api/v1/notifications?userId=550e8400-e29b-41d4-a716-446655440000&page=0&size=10"
```

### Marcar como leída

```bash
curl -X PATCH http://localhost:8082/api/v1/notifications/{id}/read
```

---

## Fase futura — Integración Kafka

El diseño actual está preparado para recibir notificaciones vía eventos Kafka sin modificar el dominio ni los casos de uso. Solo hay que añadir un nuevo módulo de entrada:

```
arqui-notification-ms-infra-input-kafka/
└── KafkaNotificationConsumer  →  llama a SendNotificationUseCase
```

El contrato de entrada (Avro schema) definirá el evento `NotificationRequestedEvent`.
Los casos de uso y el dominio no cambian — solo se añade un puerto de entrada nuevo.

---

## Decisiones de arquitectura

| Decisión | Alternativa descartada | Razón |
|---|---|---|
| SSE para web push | WebSocket | SSE es unidireccional y suficiente; WebSocket añade complejidad innecesaria |
| Spring Data JDBC | Spring Data JPA | Sin sesión de persistencia, sin lazy loading, más predecible |
| Módulo separado para canales | Incluir en persistence | Email/SMS/SSE tienen dependencias radicalmente distintas a JDBC |
| SMS como stub | Integrar Twilio directamente | Mantiene el dominio desacoplado; Twilio es un detalle de infraestructura |
| Virtual Threads habilitados | WebFlux reactivo | Servicio I/O-bound; Virtual Threads permiten modelo imperativo sin overhead |
| `WebSseNotificationOutAdapter` implementa 2 puertos | Dos adapters distintos | Evita que `infra-input-rest` dependa de `infra-output-channels` |

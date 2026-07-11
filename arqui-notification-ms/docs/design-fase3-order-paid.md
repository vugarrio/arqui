# Diseño técnico — Fase 3: consumer de `OrderPaid` en notification-ms

> Entrada: [analysis-fase3-order-paid.md](analysis-fase3-order-paid.md). Resuelve las
> decisiones D-F3-1..4 que dejó el análisis. El micro es EXISTENTE (Boot 4.0.5,
> `com.empresa.notification`, estilo propio: `@Service` en application, ports `XxxOutPort`
> en `application/output`, adapters `XxxOutAdapter`) — todo lo nuevo respeta ese estilo,
> no el de los micros nuevos.

## D-F3-1 — Dónde vive el consumer: submódulo `-messaging` nuevo

La infraestructura del micro ya se parte por adapter (`-rest`, `-channels`, `-persistence`);
el consumer de Kafka es un tipo de adapter nuevo → submódulo
**`arqui-notification-ms-infrastructure-messaging`**. Dentro:

```
com.empresa.notification.messaging/
├── consumer/   OrderEventsConsumer (@KafkaListener) + KafkaConsumerConfig (DLQ)
└── userdirectory/  UserDirectoryOutAdapter (REST a user-ms, cuenta de servicio)
```

El adapter de `UserDirectory` va aquí (y no en un submódulo propio) porque existe para
servir el flujo del consumer; si otro flujo lo necesitara, se extrae entonces.

**`processed_events`**: el adapter (`ProcessedEventOutAdapter`) va en `-persistence`
(es persistencia). La tabla va a **los dos mecanismos de esquema del micro**:
`db/schema.sql` (local usa `sql.init`, Liquibase desactivado) y `changelog-0002.xml`
(agregadores dev/pre/pro) — deuda de coherencia ya conocida del micro, no se arregla aquí.

## D-F3-2 — Trazabilidad pedido→notificación: por contenido, sin tocar el modelo

El `orderId` viaja en el subject ("Confirmación de tu pedido a1b2c3d4") y en el body.
Ampliar el agregado `Notification` con una referencia al pedido es ceremonia sin consumidor
hoy (nadie consulta "notificaciones del pedido X"). Si fase 4 lo pide, será una columna
nullable + migración trivial.

## D-F3-3 — Port `UserDirectoryOutPort` + adapter REST con cuenta de servicio

```java
// application/output — estilo del micro
public interface UserDirectoryOutPort {
    Optional<RecipientContact> emailOf(UserId userId);
}
```

`UserDirectoryOutAdapter` (messaging): `RestClient` contra user-ms (`:8081` directo, NO por
el gateway: tráfico interno servicio-a-servicio; el gateway es para clientes).
- Login `POST /auth/login` con la cuenta de servicio (`svc-notification@empresa.com`,
  seed nuevo `104-seed-service-accounts.xml` en user-ms, context=local, rol ROLE_USER),
  token cacheado en memoria; ante 401 (token caducado, viven ~15 min) re-login UNA vez y
  reintento.
- `GET /users/{id}` → campo `email` → `RecipientContact`. 404 → `Optional.empty()`
  (usuario borrado: el caso de uso lo trata como no-entregable, no como error de sistema).
- Interim consciente hasta OAuth2 (fase 5): la cuenta de servicio se sustituye por
  client-credentials sin tocar el port.

## D-F3-4 — Orquestación como caso de uso; composición en application

```java
// application/usecase — estilo del micro (@Service)
ProcessOrderPaidUseCase.process(ProcessOrderPaidCommand)
```

1. `processedEventOutPort.alreadyProcessed(eventId)` → sí: no-op (idempotencia).
2. `userDirectoryOutPort.emailOf(userId)` → vacío: WARN + marcar procesado (no-entregable
   definitivo: reintentarlo no hará aparecer al usuario).
3. Componer subject/body (`OrderPaidEmailComposer`, clase pura de application: es formateo
   de datos de negocio, testeable sin Spring) → sección "Tus descargas" con los
   `digitalAssetRef` de las líneas DIGITAL.
4. `sendNotificationUseCase.send(...)` — el caso de uso EXISTENTE (canal EMAIL, HIGH).
5. `processedEventOutPort.markProcessed(eventId)`.

**Semántica de entrega (honesta)**: at-least-once con dedupe check→send→mark. SMTP no es
transaccional: un crash entre 4 y 5 duplicaría el email en el reprocesado — ventana asumida
y documentada (la alternativa, mark→send, pierde emails, que es peor). El micro no usa
`@Transactional` en ningún sitio; no se introduce aquí.

## Consumer y DLQ (patrón order-ms §4.5)

- `@KafkaListener` topic `arqui.order.events`, grupo `notification-ms`.
- El topic también lleva `OrderExpired`: **se ignora con ack** (sin procesado, sin DLQ —
  no es un error, simplemente no nos incumbe en fase 3).
- Envelope inválido / `schemaVersion` ≠ 1 → excepción no-reintentable → DLQ
  **`arqui.notification.dlq.order-events`** (DefaultErrorHandler + DeadLetterPublishingRecoverer).
- Fallos transitorios (user-ms caído, SMTP caído) → reintentos con backoff del
  DefaultErrorHandler y, agotados, DLQ. Reprocesar la DLQ reenvía.
- Contract test del consumidor contra
  `arqui-order-ms/contracts/order-paid.v1.schema.json` (patrón ya rodado).

## Configuración

| Clave | local | cloud |
|---|---|---|
| `spring.kafka.bootstrap-servers` | `localhost:9092` | `${KAFKA_BROKERS}` |
| `notification.user-directory.base-url` | `http://localhost:8081` | `${USER_MS_URL}` |
| `notification.user-directory.service-account.email/password` | `svc-notification@empresa.com` / dev | `${SVC_NOTIFICATION_*}` |
| `notification.order-events.topic` / `.dlq` | `arqui.order.events` / `arqui.notification.dlq.order-events` | ídem |

## Plan de tests

| Qué | Cómo |
|---|---|
| Composer (subject, body, desglose IVA, sección descargas solo si hay digitales) | JUnit puro en application |
| Envelope: parse OK, skip OrderExpired, versión desconocida → no-reintentable | JUnit en messaging |
| Contrato: el sample que parsea el consumer valida contra el schema v1 de order-ms | json-schema-validator en messaging |
| Use case: idempotencia, usuario inexistente, orden de pasos | JUnit + dobles a mano (estilo del micro) |
| E2E real (criterio de la fase) | compra completa → email visible en mailpit (:8025) — verificación manual/orquestador |

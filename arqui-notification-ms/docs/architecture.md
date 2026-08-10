# Arquitectura interna — arqui-notification-ms

Reglas por capa (naming común: [../../docs/conventions.md](../../docs/conventions.md)).

## Contrato por módulo

### `domain`
- Java puro. Agregado `Notification` con máquina de estados (`NotificationStatus`):
  las transiciones inválidas lanzan `InvalidNotificationStateException`.
- Eventos de dominio (`NotificationSentEvent`, `NotificationReadEvent`, `NotificationFailedEvent`)
  son **in-process**: no hay broker (ver [../../docs/architecture.md](../../docs/architecture.md)).

### `application`
- Casos de uso de creación (unitaria y bulk), entrega, marcado de lectura y consulta.
- Decide el canal según la notificación; no conoce SMTP, SSE ni proveedores de SMS.

### `infrastructure`
- `-rest`: contrato OpenAPI + controllers generados + endpoint SSE (`/notifications/stream`).
- `-channels`: un adapter de salida por canal (`email/`, `sms/`, `web/`). Añadir un canal nuevo
  = nuevo paquete con su adapter implementando el puerto de salida; nada más cambia.
- `-persistence`: JPA + Liquibase sobre `notificationdb`.

### `bootstrap`
- Composition root fino; perfiles: `application-local.yml` usa mailpit (:1025) como SMTP.

## Flujo SSE actual (single-pod)

```
POST /notifications ──► caso de uso ──► persistencia (notificationdb)
                                   └──► WebSseNotificationOutAdapter ──► emisores SSE en memoria
GET /notifications/stream ◄─────────────────────────────────────────────┘ (conexiones del pod)
```

- El fan-out vive **en memoria del pod**: con más de un pod, cada cliente solo recibe lo que
  entra por su pod. Ese límite y su solución (Redis pub/sub para distribución, Kafka para
  ingesta, Postgres para replay) están diseñados en [sse-multipod-fanout.md](sse-multipod-fanout.md)
  — **no implementados**; no asumas esa infraestructura en tareas actuales.

## Validación antes de cerrar una tarea

1. `mvn install` desde el parent del micro; tests relacionados si existen ([testing.md](testing.md)).
2. Si tocaste el contrato: regenerar y revisar [dependencies.md](dependencies.md).
3. Si tocaste un canal: probar en local con mailpit (email) o un cliente SSE (`curl -N`).

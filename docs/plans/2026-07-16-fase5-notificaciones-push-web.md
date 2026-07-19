# Fase 5 — Notificaciones push web en tiempo real (SSE) · Plan de implementación

> **Estado: COMPLETADO y verificado E2E (2026-07-19).** Las 18 tasks ejecutadas en
> `claude/fase5-notificaciones-push`. Verificación E2E en local: stream por el gateway con
> heartbeat, push directo vía Redis, compra completa en navegador con toasts de
> pagado/enviado/entregado sin refrescar, campanita con contador y markAsRead, catch-up al
> reconectar y multi-pod real (publicado en un pod :8092, entregado por el stream del otro :8082).

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que un usuario logado en la web React reciba en tiempo real (toast + campanita) los hitos de su pedido — pagado, enviado, entregado — sin refrescar, y que el sistema funcione con varios pods de notification-ms.

**Architecture:** order-ms emite `OrderShipped`/`OrderDelivered` v1 por su outbox al tópico existente `arqui.order.events`; notification-ms los consume (y también `OrderPaid`) y genera notificaciones de canal `Web` además del email; la entrega al navegador sigue siendo SSE, con fanout entre pods vía Redis Pub/Sub, heartbeat y catch-up de no leídas al reconectar (diseño ya aprobado en [arqui-notification-ms/docs/sse-multipod-fanout.md](../../arqui-notification-ms/docs/sse-multipod-fanout.md)); la web React abre el stream a través del gateway (que inyecta `x-user-id` desde el JWT validado) con un cliente SSE fetch-based.

**Tech Stack:** Java 25 + Spring Boot 4 (order-ms, notification-ms), Kafka (outbox + relay existentes), Redis Pub/Sub (`spring-boot-starter-data-redis`, nuevo en notification-ms), React 19 + TanStack Query/Router + sonner + `@microsoft/fetch-event-source` (nuevo en arqui-web).

**Decisiones de alcance (PO, 2026-07-16):**
- Hitos que generan push: **OrderPaid + OrderShipped + OrderDelivered** (requiere que order-ms publique los dos nuevos eventos).
- **Redis Pub/Sub incluido** en esta fase (multi-pod desde el día 1; Redis ya está en el compose).
- La ingesta Kafka del doc de diseño (§4, `notifications.inbound`) queda **fuera**: ningún gatillo se cumple aún.

## Flujo de punta a punta

Kafka trae el hecho de negocio, Postgres lo recuerda, Redis lo difunde entre pods y SSE
lo entrega al navegador. Redis Pub/Sub **no es una cola**: es broadcast efímero — la
durabilidad la pone Postgres (por eso se persiste ANTES de publicar), y lo que se pierde
en vivo lo repone el catch-up de no leídas al reconectar.

```mermaid
flowchart TB
    TOPIC{{"arqui.order.events<br/>(Kafka)"}}
    TOPIC -->|"OrderPaid v2 ·<br/>OrderShipped v1 · OrderDelivered v1"| CONS

    subgraph NMS["notification-ms — el pod al que le toque consumir"]
        CONS["OrderEventsConsumer"]
        UCP["ProcessOrderPaidUseCase"]
        UCS["ProcessOrderStatusUseCase<br/>(nuevo, fase 5)"]
        SEND["SendNotificationUseCase<br/>canal Web"]
        CONS -->|"OrderPaid"| UCP
        CONS -->|"Shipped / Delivered"| UCS
        UCP -->|"email confirmación<br/>(como hasta ahora)"| SMTP["EmailSenderOutPort → SMTP"]
        UCP -->|"push web<br/>(best-effort)"| SEND
        UCS -->|"push web"| SEND
    end

    PG[("Postgres<br/>durabilidad · no leídas · markAsRead")]
    REDIS{{"Redis Pub/Sub<br/>canal web-notifications<br/>(broadcast efímero, NO cola)"}}
    SEND -->|"1º persiste"| PG
    SEND -->|"2º PUBLISH"| REDIS

    subgraph POD1["Pod 1 — tiene la conexión SSE de Ana"]
        L1["RedisWebNotificationListener"] --> R1["LocalSseEmitterRegistry<br/>{ana → emitter} ✓"]
    end
    subgraph POD2["Pod 2 — no la tiene"]
        L2["RedisWebNotificationListener"] --> R2["LocalSseEmitterRegistry = {}<br/>✗ ignora"]
    end
    REDIS -->|"broadcast a TODOS los pods"| L1
    REDIS -->|"broadcast a TODOS los pods"| L2

    WEB["🌐 Web React (Ana)<br/>toast + campanita"]
    R1 -->|"SSE · evento notification"| WEB
    PG -.->|"catch-up de NO LEÍDAS al reconectar<br/>(GET /notifications/stream)"| WEB

    classDef infra fill:#2d3748,stroke:#63b3ed,color:#fff
    classDef domain fill:#1a365d,stroke:#90cdf4,color:#fff
    classDef store fill:#22543d,stroke:#68d391,color:#fff
    class TOPIC,REDIS,CONS,SMTP,L1,L2,R1,R2 infra
    class UCP,UCS,SEND domain
    class PG store
```

Claves de lectura:
- Shipped/Delivered **no generan email**, solo push web; el email de OrderPaid es el que ya existía.
- El push web de OrderPaid es best-effort: si falla, el email ya salió y NO se reintenta (reintentar duplicaría el email).
- Solo entrega el pod que tiene la conexión; los demás ignoran el broadcast. Si Ana está desconectada, nadie entrega — la notificación espera en Postgres y el catch-up la empuja al reconectar.

**Estado de partida verificado (2026-07-16):**
- El canal Web de notification-ms está implementado de verdad (SSE con `SseEmitter`), pero es single-pod, sin heartbeat, sin catch-up, y nadie genera notificaciones `WEB`.
- El gateway ya enruta `/api/notifications/**` y ya inyecta `x-user-id` desde el JWT validado (`UserIdPropagationFilter`), eliminando la cabecera entrante: la autenticación del stream es de serie si se entra por el gateway.
- `ShipOrderUseCaseImpl`/`DeliverOrderUseCaseImpl` no publican eventos; `markShipped`/`markDelivered` del agregado tampoco los emiten.
- La web React (`arqui-web/apps/web`) no tiene ningún cliente SSE ni API de notificaciones.
- notification-ms es resource server JWT (`anyRequest().authenticated()`): el stream necesita `Authorization` → `EventSource` nativo no vale, el cliente será fetch-based.
- Pedidos 100 % digitales: `markPaid` los deja directamente en `DELIVERED` sin pasar por ship/deliver — su push es el de `OrderPaid` y no emiten `OrderShipped`/`OrderDelivered`. Asumido.

**Convenciones a respetar:**
- notification-ms usa Lombok en application/infra (`@Slf4j`, `@RequiredArgsConstructor`, beans `@Service`/`@Component`); order-ms NO usa Lombok y cablea use cases a mano en `BeanConfiguration` con proxy `transactional(...)`.
- Serialización de eventos: manual con Jackson 3 (`tools.jackson`) contra JSON Schema en `contracts/` — nunca binding por reflexión, nunca `KafkaTemplate` directo desde el use case (outbox + relay).
- Commits en español, estilo `feat(ámbito): …` como el historial.

**Rama de trabajo:** `claude/fase5-notificaciones-push` (crear desde la rama actual al empezar).

---

## Chunk 1 — order-ms: eventos OrderShipped y OrderDelivered v1

### Task 1: Eventos de dominio

**Files:**
- Create: `arqui-order-ms/arqui-order-ms-domain/src/main/java/com/arqui/order/domain/order/event/OrderShipped.java`
- Create: `arqui-order-ms/arqui-order-ms-domain/src/main/java/com/arqui/order/domain/order/event/OrderDelivered.java`
- Modify: `arqui-order-ms/arqui-order-ms-domain/src/main/java/com/arqui/order/domain/order/event/OrderEvent.java`
- Modify: `arqui-order-ms/arqui-order-ms-domain/src/main/java/com/arqui/order/domain/order/Order.java` (markShipped ~212, markDelivered ~220)
- Test: `arqui-order-ms/arqui-order-ms-domain/src/test/java/com/arqui/order/domain/order/OrderTest.java`

- [ ] **Step 1.1: Tests que fallan en `OrderTest`** — seguir el estilo de los tests existentes del fichero (builder/fixtures que ya use):

```java
@Test
void markShipped_emiteOrderShipped() {
    var order = pedidoPagadoConLineaFisica(); // fixture existente o análoga a las del fichero
    var now = Instant.parse("2026-07-16T10:00:00Z");

    order.markShipped(now);

    var events = order.pullDomainEvents();
    assertThat(events).hasSize(1);
    var event = (OrderShipped) events.getFirst();
    assertThat(event.orderId()).isEqualTo(order.id());
    assertThat(event.userId()).isEqualTo(order.userId());
    assertThat(event.shippedAt()).isEqualTo(now);
}

@Test
void markDelivered_emiteOrderDelivered() {
    var order = pedidoPagadoConLineaFisica();
    order.markShipped(Instant.parse("2026-07-16T10:00:00Z"));
    order.pullDomainEvents(); // descartar el OrderShipped
    var now = Instant.parse("2026-07-17T10:00:00Z");

    order.markDelivered(now);

    var events = order.pullDomainEvents();
    assertThat(events).hasSize(1);
    var event = (OrderDelivered) events.getFirst();
    assertThat(event.orderId()).isEqualTo(order.id());
    assertThat(event.userId()).isEqualTo(order.userId());
    assertThat(event.deliveredAt()).isEqualTo(now);
}
```

> Nota: si `Order` no expone `userId()` como accessor público, añadirlo (el campo `userId` existe, línea 31).

- [ ] **Step 1.2: Verificar que fallan** — `cd arqui-order-ms && ./mvnw test -pl arqui-order-ms-domain -Dtest=OrderTest` → FAIL (no compila: `OrderShipped` no existe).

- [ ] **Step 1.3: Implementar los eventos y la emisión**

`OrderShipped.java`:
```java
package com.arqui.order.domain.order.event;

import com.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.UUID;

/**
 * El gestor marcó el pedido como enviado (backoffice, fase 4; evento en fase 5).
 * Consumidor: notification-ms (push web "tu pedido está en camino"). Payload mínimo:
 * quien quiera la ficha completa tiene su réplica. Lleva userId, NUNCA email (sin PII
 * en el bus). Contrato: contracts/order-shipped.v1.schema.json.
 */
public record OrderShipped(OrderId orderId, UUID userId, Instant shippedAt) implements OrderEvent {
}
```

`OrderDelivered.java`: análogo con `deliveredAt` y javadoc "push web 'tu pedido ha sido entregado'". Contrato `contracts/order-delivered.v1.schema.json`.

`OrderEvent.java` — ampliar el sealed:
```java
public sealed interface OrderEvent permits OrderPaid, OrderExpired, OrderShipped, OrderDelivered {
}
```

`Order.java` — emitir en las transiciones (y quitar el "aplazada a fase 3" del javadoc):
```java
/** Transición de gestor (backoffice fase 4). Emite OrderShipped (fase 5). */
public void markShipped(Instant now) {
    if (!(status instanceof OrderStatus.Paid)) {
        throw new InvalidOrderStateException("SHIPPED", status.label());
    }
    this.status = new OrderStatus.Shipped(now);
    domainEvents.add(new OrderShipped(id, userId, now));
}

/** Transición de gestor (backoffice fase 4). Emite OrderDelivered (fase 5). Solo pedidos con líneas físicas. */
public void markDelivered(Instant now) {
    if (!(status instanceof OrderStatus.Shipped)) {
        throw new InvalidOrderStateException("DELIVERED", status.label());
    }
    this.status = new OrderStatus.Delivered(now);
    domainEvents.add(new OrderDelivered(id, userId, now));
}
```

- [ ] **Step 1.4: Verificar** — mismo comando → PASS. Ojo: al ampliar el sealed, `OrderEventJsonMapper` y `OutboxOrderEventPublisher` (infra) dejarán de compilar — es intencional (Task 3 los arregla); compilar solo el módulo domain en este paso.

- [ ] **Step 1.5: Commit** — `git commit -m "feat(order-ms): eventos de dominio OrderShipped y OrderDelivered"` (solo los ficheros de domain).

### Task 2: Contratos JSON Schema

**Files:**
- Create: `arqui-order-ms/contracts/order-shipped.v1.schema.json`
- Create: `arqui-order-ms/contracts/order-delivered.v1.schema.json`

- [ ] **Step 2.1: Escribir los schemas** — espejo del estilo de `order-expired.v1.schema.json`:

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "https://arqui.local/contracts/order-shipped.v1.schema.json",
  "title": "OrderShipped v1",
  "description": "El gestor marcó el pedido como enviado (backoffice). Consumidor: notification-ms (push web). Payload mínimo: la ficha completa vive en la réplica de cada consumidor. Lleva userId, NUNCA email (sin PII en el bus).",
  "type": "object",
  "additionalProperties": false,
  "required": ["eventId", "eventType", "schemaVersion", "occurredOn", "aggregateId", "payload"],
  "properties": {
    "eventId": { "type": "string", "format": "uuid" },
    "eventType": { "const": "OrderShipped" },
    "schemaVersion": { "const": 1 },
    "occurredOn": { "type": "string", "format": "date-time" },
    "aggregateId": { "type": "string", "format": "uuid" },
    "payload": {
      "type": "object",
      "additionalProperties": false,
      "required": ["orderId", "userId", "shippedAt"],
      "properties": {
        "orderId": { "type": "string", "format": "uuid" },
        "userId": { "type": "string", "format": "uuid" },
        "shippedAt": { "type": "string", "format": "date-time" }
      }
    }
  }
}
```

`order-delivered.v1.schema.json`: análogo (`OrderDelivered`, `deliveredAt`).

- [ ] **Step 2.2: Commit** — `git commit -m "docs(order-ms): contratos order-shipped.v1 y order-delivered.v1"`.

### Task 3: Serialización y outbox

**Files:**
- Modify: `arqui-order-ms/arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-messaging/src/main/java/com/arqui/order/infrastructure/messaging/outbox/OrderEventJsonMapper.java`
- Modify: `arqui-order-ms/arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-messaging/src/main/java/com/arqui/order/infrastructure/messaging/outbox/OutboxOrderEventPublisher.java`
- Test: `arqui-order-ms/arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-messaging/src/test/java/com/arqui/order/infrastructure/messaging/OrderEventProducerContractTest.java`

- [ ] **Step 3.1: Tests de contrato que fallan** — el fichero ya valida los payloads del mapper contra los schemas de `contracts/`; añadir dos casos siguiendo el patrón exacto de los existentes (mismo helper de validación):

```java
@Test
void orderShipped_cumpleSuContrato() {
    var event = new OrderShipped(OrderId.of(UUID.randomUUID()), UUID.randomUUID(),
            Instant.parse("2026-07-16T10:00:00Z"));

    var mapped = OrderEventJsonMapper.map(event);

    assertThat(mapped.eventType()).isEqualTo("OrderShipped");
    assertThat(mapped.schemaVersion()).isEqualTo(1);
    validarContraSchema(mapped, event, "order-shipped.v1.schema.json"); // helper existente del test
}
```

(y el gemelo `orderDelivered_cumpleSuContrato`).

- [ ] **Step 3.2: Verificar que falla** — `./mvnw test -pl arqui-order-ms-infrastructure/arqui-order-ms-infrastructure-messaging -Dtest=OrderEventProducerContractTest` → FAIL (switch no exhaustivo: no compila).

- [ ] **Step 3.3: Implementar** — en `OrderEventJsonMapper.map(...)`:

```java
case OrderShipped e -> new MappedEvent("OrderShipped", 1, orderShippedPayload(e));
case OrderDelivered e -> new MappedEvent("OrderDelivered", 1, orderDeliveredPayload(e));
```

```java
private static String orderShippedPayload(OrderShipped e) {
    ObjectNode node = MAPPER.createObjectNode();
    node.put("orderId", e.orderId().value().toString());
    node.put("userId", e.userId().toString());
    node.put("shippedAt", e.shippedAt().toString());
    return MAPPER.writeValueAsString(node);
}
```

(y el gemelo `orderDeliveredPayload`). En `OutboxOrderEventPublisher`, ampliar los dos switch:

```java
private static UUID aggregateId(OrderEvent event) {
    return switch (event) {
        case OrderPaid e -> e.orderId().value();
        case OrderExpired e -> e.orderId().value();
        case OrderShipped e -> e.orderId().value();
        case OrderDelivered e -> e.orderId().value();
    };
}

private static Instant occurredOn(OrderEvent event) {
    return switch (event) {
        case OrderPaid e -> e.paidAt();
        case OrderExpired e -> e.expiredAt();
        case OrderShipped e -> e.shippedAt();
        case OrderDelivered e -> e.deliveredAt();
    };
}
```

El relay (`OrderOutboxRelay`) es genérico por `event_type`: **no se toca**.

- [ ] **Step 3.4: Verificar** — mismo comando → PASS.

- [ ] **Step 3.5: Commit** — `git commit -m "feat(order-ms): OrderShipped/OrderDelivered por el outbox (mapper + publisher)"`.

### Task 4: Los use cases de backoffice publican

**Files:**
- Modify: `arqui-order-ms/arqui-order-ms-application/src/main/java/com/arqui/order/application/order/usecase/ShipOrderUseCaseImpl.java`
- Modify: `arqui-order-ms/arqui-order-ms-application/src/main/java/com/arqui/order/application/order/usecase/DeliverOrderUseCaseImpl.java`
- Modify: `arqui-order-ms/arqui-order-ms-boot/src/main/java/com/arqui/order/boot/config/BeanConfiguration.java` (beans ~215 y ~221)
- Test: `arqui-order-ms/arqui-order-ms-application/src/test/java/com/arqui/order/application/order/usecase/ShipOrderUseCaseImplTest.java` (crear si no existe; espejo del estilo de los tests de application existentes, con mocks Mockito)

- [ ] **Step 4.1: Test que falla**

```java
@Test
void execute_publicaOrderShippedEnLaMismaTransaccion() {
    var order = pedidoPagado();
    when(orderRepository.findById(order.id())).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.execute(order.id());

    verify(orderEventPublisher).publish(argThat(events ->
            events.size() == 1 && events.getFirst() instanceof OrderShipped));
}
```

- [ ] **Step 4.2: Verificar que falla** — `./mvnw test -pl arqui-order-ms-application -Dtest=ShipOrderUseCaseImplTest` → FAIL (constructor sin publisher).

- [ ] **Step 4.3: Implementar** — añadir `OrderEventPublisher` al constructor y publicar tras el save (patrón exacto de `HandlePaymentOutcomeUseCaseImpl.confirmPaid`, I-10):

```java
@Override
public Order execute(OrderId orderId) {
    var order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException(orderId.value().toString()));
    order.markShipped(clock.instant());
    var saved = orderRepository.save(order);
    orderEventPublisher.publish(order.pullDomainEvents()); // outbox, misma tx (I-10)
    log.info("Pedido {} → SHIPPED (backoffice)", orderId.value());
    return saved;
}
```

Mismo cambio en `DeliverOrderUseCaseImpl`. En `BeanConfiguration`, añadir el parámetro `OrderEventPublisher orderEventPublisher` a los dos beans (los métodos ya reciben `PlatformTransactionManager`; el proxy `transactional(...)` garantiza que outbox y save comparten transacción).

- [ ] **Step 4.4: Verificar todo el micro** — `cd arqui-order-ms && ./mvnw test` → verde (incluye ArchUnit). Los ITs necesitan Docker: `export DOCKER_HOST=unix://$HOME/.rd/docker.sock TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock` (Rancher Desktop).

- [ ] **Step 4.5: Commit** — `git commit -m "feat(order-ms): ship/deliver publican OrderShipped/OrderDelivered v1 al outbox"`.

### Task 5: IT de backoffice verifica el outbox

**Files:**
- Modify: `arqui-order-ms/arqui-order-ms-boot/src/test/java/com/arqui/order/boot/it/AdminBackofficeIT.java`

- [ ] **Step 5.1: Ampliar el IT** — tras el ship (y el deliver) existentes, asertar la fila del outbox con el `JdbcTemplate`/patrón que ya use el IT:

```java
var eventTypes = jdbcTemplate.queryForList(
        "SELECT event_type FROM outbox WHERE aggregate_id = ? ORDER BY id",
        String.class, orderId);
assertThat(eventTypes).contains("OrderShipped");
```

- [ ] **Step 5.2: Verificar** — `./mvnw verify -pl arqui-order-ms-boot -Dit.test=AdminBackofficeIT` (con las vars de Docker) → PASS.

- [ ] **Step 5.3: Commit** — `git commit -m "test(order-ms): AdminBackofficeIT verifica OrderShipped/OrderDelivered en el outbox"`.

---

## Chunk 2 — notification-ms: consumir los hitos y generar canal Web

### Task 6: Parser del envelope de estado

**Files:**
- Create: `arqui-notification-ms/arqui-notification-ms-application/src/main/java/com/empresa/notification/usecase/ProcessOrderStatusCommand.java`
- Create: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-messaging/src/main/java/com/empresa/notification/messaging/consumer/OrderStatusEnvelope.java`
- Test: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-messaging/src/test/java/com/empresa/notification/messaging/consumer/OrderStatusEnvelopeTest.java`

- [ ] **Step 6.1: Command en application** (sin lógica, compila ya):

```java
package com.empresa.notification.usecase;

import java.time.Instant;
import java.util.UUID;

/**
 * Hito de estado del pedido (fase 5): OrderShipped u OrderDelivered de arqui.order.events.
 * Genera notificación de canal Web (push in-app); no hay email para estos hitos.
 */
public record ProcessOrderStatusCommand(
        UUID eventId,
        UUID orderId,
        UUID userId,
        Instant occurredOn,
        Milestone milestone) {

    public enum Milestone { SHIPPED, DELIVERED }

    public ProcessOrderStatusCommand {
        if (eventId == null) throw new IllegalArgumentException("eventId es obligatorio");
        if (orderId == null) throw new IllegalArgumentException("orderId es obligatorio");
        if (userId == null) throw new IllegalArgumentException("userId es obligatorio");
        if (occurredOn == null) throw new IllegalArgumentException("occurredOn es obligatorio");
        if (milestone == null) throw new IllegalArgumentException("milestone es obligatorio");
    }
}
```

- [ ] **Step 6.2: Tests del parser que fallan** — espejo de `OrderPaidEnvelopeTest`:

```java
@Test
void parseaOrderShippedV1() {
    var raw = """
            {"eventId":"11111111-1111-1111-1111-111111111111","eventType":"OrderShipped",
             "schemaVersion":1,"occurredOn":"2026-07-16T10:00:00Z",
             "aggregateId":"22222222-2222-2222-2222-222222222222",
             "payload":{"orderId":"22222222-2222-2222-2222-222222222222",
                        "userId":"33333333-3333-3333-3333-333333333333",
                        "shippedAt":"2026-07-16T10:00:00Z"}}""";

    var command = OrderStatusEnvelope.parse(raw).orElseThrow();

    assertThat(command.milestone()).isEqualTo(ProcessOrderStatusCommand.Milestone.SHIPPED);
    assertThat(command.occurredOn()).isEqualTo(Instant.parse("2026-07-16T10:00:00Z"));
}

@Test
void ignoraOtrosTipos() {
    assertThat(OrderStatusEnvelope.parse("{\"eventType\":\"OrderPaid\",\"schemaVersion\":2}")).isEmpty();
}

@Test
void versionDesconocidaVaADlq() {
    var raw = "{\"eventType\":\"OrderShipped\",\"schemaVersion\":99}";
    assertThatThrownBy(() -> OrderStatusEnvelope.parse(raw))
            .isInstanceOf(OrderStatusEnvelope.UnsupportedEventException.class);
}
```

(añadir el caso `parseaOrderDeliveredV1` con `deliveredAt`).

- [ ] **Step 6.3: Verificar que fallan** — `cd arqui-notification-ms && ./mvnw test -pl arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-messaging -Dtest=OrderStatusEnvelopeTest` → FAIL.

- [ ] **Step 6.4: Implementar `OrderStatusEnvelope`** — patrón exacto de `OrderPaidEnvelope` (Jackson 3 a mano, `Optional.empty()` para tipos ajenos, excepción propia para versión desconocida):

```java
package com.empresa.notification.messaging.consumer;

import com.empresa.notification.usecase.ProcessOrderStatusCommand;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Parser explícito de OrderShipped/OrderDelivered v1 (fase 5) → ProcessOrderStatusCommand.
 * Mismo patrón que OrderPaidEnvelope: a mano contra el Published Language de order-ms
 * (contracts/order-shipped.v1 y order-delivered.v1), empty() para tipos ajenos,
 * UnsupportedEventException → DLQ para versión desconocida.
 */
public final class OrderStatusEnvelope {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private OrderStatusEnvelope() {
    }

    public static final class UnsupportedEventException extends RuntimeException {
        public UnsupportedEventException(String message) {
            super(message);
        }
    }

    public static Optional<ProcessOrderStatusCommand> parse(String rawMessage) {
        JsonNode root = MAPPER.readTree(rawMessage);
        JsonNode typeNode = root.path("eventType");
        String eventType = typeNode.isMissingNode() || typeNode.isNull() ? null : typeNode.asString();

        var milestone = switch (eventType) {
            case "OrderShipped" -> ProcessOrderStatusCommand.Milestone.SHIPPED;
            case "OrderDelivered" -> ProcessOrderStatusCommand.Milestone.DELIVERED;
            case null, default -> null;
        };
        if (milestone == null) {
            return Optional.empty();
        }

        int schemaVersion = root.path("schemaVersion").asInt(-1);
        if (schemaVersion != 1) {
            throw new UnsupportedEventException(
                    "schemaVersion no soportada para " + eventType + ": " + schemaVersion);
        }

        JsonNode payload = root.path("payload");
        String occurredOnField = milestone == ProcessOrderStatusCommand.Milestone.SHIPPED
                ? "shippedAt" : "deliveredAt";

        return Optional.of(new ProcessOrderStatusCommand(
                UUID.fromString(text(root, "eventId")),
                UUID.fromString(text(payload, "orderId")),
                UUID.fromString(text(payload, "userId")),
                Instant.parse(text(payload, occurredOnField)),
                milestone));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("Campo obligatorio ausente en el evento: " + field);
        }
        return value.asString();
    }
}
```

- [ ] **Step 6.5: Verificar** — mismo comando → PASS.

- [ ] **Step 6.6: Commit** — `git commit -m "feat(notification-ms): parser de OrderShipped/OrderDelivered v1"`.

### Task 7: Use case ProcessOrderStatus (push web + idempotencia)

**Files:**
- Create: `arqui-notification-ms/arqui-notification-ms-application/src/main/java/com/empresa/notification/usecase/ProcessOrderStatusUseCase.java`
- Create: `arqui-notification-ms/arqui-notification-ms-application/src/main/java/com/empresa/notification/usecase/ProcessOrderStatusUseCaseImpl.java`
- Create: `arqui-notification-ms/arqui-notification-ms-application/src/main/java/com/empresa/notification/usecase/OrderStatusWebComposer.java`
- Test: `arqui-notification-ms/arqui-notification-ms-application/src/test/java/com/empresa/notification/usecase/ProcessOrderStatusUseCaseImplTest.java`
- Test: `arqui-notification-ms/arqui-notification-ms-application/src/test/java/com/empresa/notification/usecase/OrderStatusWebComposerTest.java`

- [ ] **Step 7.1: Tests que fallan** — espejo de `ProcessOrderPaidUseCaseImplTest` (mocks de `ProcessedEventOutPort` y `SendNotificationUseCase`):

```java
@Test
void generaNotificacionWebParaShipped() {
    when(processedEventPort.alreadyProcessed(cmd.eventId())).thenReturn(false);
    when(sendNotificationUseCase.send(any())).thenReturn(notificacionSent());

    var result = useCase.process(cmd);

    assertThat(result).isEqualTo(ProcessOrderStatusUseCase.Result.PROCESSED);
    var captor = ArgumentCaptor.forClass(SendNotificationCommand.class);
    verify(sendNotificationUseCase).send(captor.capture());
    assertThat(captor.getValue().channel())
            .isEqualTo(new NotificationChannel.Web(cmd.userId().toString()));
    verify(processedEventPort).markProcessed(cmd.eventId());
}

@Test
void duplicadoEsNoOp() { ... }        // alreadyProcessed=true → DUPLICATE, sin send

@Test
void canalFailedNoMarcaYLanza() { ... } // status Failed → excepción, sin markProcessed (retry/DLQ)
```

Y para el composer:
```java
@Test
void componeTextoDeShipped() {
    var content = OrderStatusWebComposer.compose(cmd(SHIPPED));
    assertThat(content.subject()).isEqualTo("Pedido enviado");
    assertThat(content.body()).contains(cmd.orderId().toString().substring(0, 8));
}
```

- [ ] **Step 7.2: Verificar que fallan** — `./mvnw test -pl arqui-notification-ms-application -Dtest='ProcessOrderStatus*,OrderStatusWebComposerTest'` → FAIL.

- [ ] **Step 7.3: Implementar**

`ProcessOrderStatusUseCase.java`:
```java
package com.empresa.notification.usecase;

/** Puerto in del hito de estado (fase 5): OrderShipped/OrderDelivered → push web. */
public interface ProcessOrderStatusUseCase {

    enum Result { PROCESSED, DUPLICATE }

    Result process(ProcessOrderStatusCommand command);
}
```

`OrderStatusWebComposer.java`:
```java
package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.NotificationContent;

/** Textos del push web por hito. El body referencia el pedido por su prefijo corto. */
public final class OrderStatusWebComposer {

    private OrderStatusWebComposer() {
    }

    public static NotificationContent compose(ProcessOrderStatusCommand command) {
        String shortId = command.orderId().toString().substring(0, 8);
        return switch (command.milestone()) {
            case SHIPPED -> NotificationContent.of("Pedido enviado",
                    "Tu pedido " + shortId + " está en camino.");
            case DELIVERED -> NotificationContent.of("Pedido entregado",
                    "Tu pedido " + shortId + " ha sido entregado. ¡Gracias por tu compra!");
        };
    }
}
```

`ProcessOrderStatusUseCaseImpl.java` — misma semántica de reintentos que `ProcessOrderPaidUseCaseImpl` (Failed → lanzar SIN marcar; el consumer reintenta/DLQ). Sin `UserDirectoryOutPort`: el destinatario del canal Web es el propio userId.

```java
package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.ProcessedEventOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Hito de estado del pedido (fase 5): idempotencia → componer → push web → marcar.
 * Sin resolución de destinatario: el canal Web entrega por userId (no hay email).
 * Un Failed del canal (p. ej. Redis caído) sale como excepción SIN marcar el evento:
 * el consumer reintenta con backoff y, agotado, DLQ — misma semántica que OrderPaid.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessOrderStatusUseCaseImpl implements ProcessOrderStatusUseCase {

    private final ProcessedEventOutPort processedEventPort;
    private final SendNotificationUseCase sendNotificationUseCase;

    @Override
    public Result process(ProcessOrderStatusCommand command) {
        if (processedEventPort.alreadyProcessed(command.eventId())) {
            log.info("{} {} ya procesado (pedido {}): no-op",
                    command.milestone(), command.eventId(), command.orderId());
            return Result.DUPLICATE;
        }

        String userId = command.userId().toString();
        var notification = sendNotificationUseCase.send(new SendNotificationCommand(
                new UserId(command.userId()),
                new NotificationChannel.Web(userId),
                NotificationPriority.NORMAL, // no existe MEDIUM; HIGH se reserva al email transaccional
                OrderStatusWebComposer.compose(command),
                RecipientContact.of(userId)));
        if (notification.getStatus() instanceof NotificationStatus.Failed failed) {
            throw new IllegalStateException("El canal web falló para el pedido "
                    + command.orderId() + ": " + failed.reason());
        }

        processedEventPort.markProcessed(command.eventId());
        log.info("{} {} procesado: push web del pedido {} generado",
                command.milestone(), command.eventId(), command.orderId());
        return Result.PROCESSED;
    }
}
```

> Verificar el constructor real de `UserId` (si es `new UserId(UUID)` o `UserId.of(...)`) y la firma de `NotificationPriority.MEDIUM` antes de dar por bueno el código.

- [ ] **Step 7.4: Verificar** — mismo comando → PASS.

- [ ] **Step 7.5: Commit** — `git commit -m "feat(notification-ms): use case ProcessOrderStatus genera push web de shipped/delivered"`.

### Task 8: OrderPaid también genera push web (best-effort)

**Files:**
- Modify: `arqui-notification-ms/arqui-notification-ms-application/src/main/java/com/empresa/notification/usecase/ProcessOrderPaidUseCaseImpl.java`
- Test: `arqui-notification-ms/arqui-notification-ms-application/src/test/java/com/empresa/notification/usecase/ProcessOrderPaidUseCaseImplTest.java`

- [ ] **Step 8.1: Tests que fallan**

```java
@Test
void ademasDelEmailGeneraPushWeb() {
    // email OK → debe haber un segundo send con canal Web
    var captor = ArgumentCaptor.forClass(SendNotificationCommand.class);
    verify(sendNotificationUseCase, times(2)).send(captor.capture());
    assertThat(captor.getAllValues())
            .extracting(c -> c.channel().channelType())
            .containsExactly("EMAIL", "WEB");
}

@Test
void elPushWebFallidoNoBloqueaNiRepiteElEmail() {
    // email Sent, web Failed → PROCESSED igualmente y markProcessed llamado
}
```

- [ ] **Step 8.2: Verificar que fallan.**

- [ ] **Step 8.3: Implementar** — tras el envío del email (y su check de Failed), antes de `markProcessed`:

```java
// Push web best-effort (fase 5): el email es el canal crítico y YA salió — un fallo
// aquí no debe reintentarse (reintentar duplicaría el email). Si el usuario no está
// conectado, la notificación queda persistida y la entrega el catch-up al reconectar.
var webNotification = sendNotificationUseCase.send(new SendNotificationCommand(
        userId,
        new NotificationChannel.Web(command.userId().toString()),
        NotificationPriority.NORMAL,
        NotificationContent.of("Pedido confirmado",
                "Tu pedido " + command.orderId().toString().substring(0, 8)
                        + " está pagado. Te avisaremos cuando salga."),
        RecipientContact.of(command.userId().toString())));
if (webNotification.getStatus() instanceof NotificationStatus.Failed failed) {
    log.warn("OrderPaid {}: push web fallido (no bloquea): {}", command.eventId(), failed.reason());
}
```

- [ ] **Step 8.4: Verificar** — `./mvnw test -pl arqui-notification-ms-application` → verde completo.

- [ ] **Step 8.5: Commit** — `git commit -m "feat(notification-ms): OrderPaid genera también push web best-effort"`.

### Task 9: Routing en el consumer

**Files:**
- Modify: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-messaging/src/main/java/com/empresa/notification/messaging/consumer/OrderEventsConsumer.java`

- [ ] **Step 9.1: Implementar el routing** (el comportamiento fino ya está cubierto por los tests de envelope y use case):

```java
@KafkaListener(
        topics = "${notification.order-events.topic:arqui.order.events}",
        groupId = "${notification.order-events.group:notification-ms}")
public void onOrderEvent(String message) {
    var paid = OrderPaidEnvelope.parse(message);
    if (paid.isPresent()) {
        var result = processOrderPaidUseCase.process(paid.get());
        log.debug("OrderPaid {} → {}", paid.get().eventId(), result);
        return;
    }
    OrderStatusEnvelope.parse(message).ifPresentOrElse(
            command -> {
                var result = processOrderStatusUseCase.process(command);
                log.debug("{} {} → {}", command.milestone(), command.eventId(), result);
            },
            () -> log.debug("Evento de pedido de otro tipo: ignorado (fase 5 procesa Paid/Shipped/Delivered)"));
}
```

(inyectar `ProcessOrderStatusUseCase` por constructor; actualizar el javadoc de la clase).

- [ ] **Step 9.2: Verificar el micro completo** — `cd arqui-notification-ms && ./mvnw test` → verde (ArchUnit incluido).

- [ ] **Step 9.3: Commit** — `git commit -m "feat(notification-ms): el consumer enruta OrderShipped/OrderDelivered al nuevo use case"`.

---

## Chunk 3 — notification-ms: SSE robusto + fanout Redis Pub/Sub

Implementa la propuesta de [sse-multipod-fanout.md](../../arqui-notification-ms/docs/sse-multipod-fanout.md) §5-§8 (distribución Redis + durabilidad Postgres + heartbeat). El adapter actual `WebSseNotificationOutAdapter` se descompone; el port `WebNotificationOutPort`, el use case y el dominio **no se tocan** (§7).

### Task 10: Registro local de emitters + heartbeat

**Files:**
- Create: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/com/empresa/notification/channels/web/LocalSseEmitterRegistry.java`
- Create: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/com/empresa/notification/channels/web/SseEventPayloads.java`
- Modify: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/com/empresa/notification/channels/web/WebSseNotificationOutAdapter.java` (adelgazar: delega en el registro)
- Test: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/test/java/com/empresa/notification/channels/web/LocalSseEmitterRegistryTest.java`

- [ ] **Step 10.1: Tests que fallan** — registro/reemplazo/eliminación y entrega local (con `SseEmitter` real y un mock del send no hace falta: usar emitters reales y verificar que `deliver` devuelve false sin conexión):

```java
@Test
void deliverSinEmitterDevuelveFalse() {
    var registry = new LocalSseEmitterRegistry();
    assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
}

@Test
void registrarSegundoEmitterCompletaElAnterior() { ... }

@Test
void heartbeatEliminaEmittersMuertos() { ... } // emitter cuyo send lanza IOException desaparece del registro
```

- [ ] **Step 10.2: Verificar que fallan.**

- [ ] **Step 10.3: Implementar**

`SseEventPayloads.java`: extraer tal cual `buildEventPayload`/`escapeJson` del adapter actual como métodos estáticos (`public static String of(Notification n)`).

`LocalSseEmitterRegistry.java`:
```java
package com.empresa.notification.channels.web;

import com.empresa.notification.output.SseEmitterRegistryPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Registro LOCAL de conexiones SSE de este pod (fase 5, sse-multipod-fanout §7).
 * La distribución entre pods es cosa del fanout (Redis Pub/Sub); aquí solo vive
 * el mapa userId → emitter y la entrega física por la conexión de este proceso.
 *
 * Heartbeat (§8): comentario SSE cada N segundos para que LB/ingress no corten la
 * conexión ociosa; un send fallido delata la conexión muerta y la retira del mapa.
 */
@Slf4j
@Component
public class LocalSseEmitterRegistry implements SseEmitterRegistryPort {

    private final ConcurrentMap<String, SseEmitter> activeEmitters = new ConcurrentHashMap<>();

    @Override
    public void registerEmitter(String userId, SseEmitter emitter) {
        SseEmitter previous = activeEmitters.put(userId, emitter);
        if (previous != null) {
            log.info("Reemplazando emitter SSE anterior para userId={}", userId);
            previous.complete();
        }
        log.info("Emitter SSE registrado para userId={}. Total activos: {}", userId, activeEmitters.size());
    }

    @Override
    public void removeEmitter(String userId) {
        activeEmitters.remove(userId);
        log.info("Emitter SSE eliminado para userId={}. Total activos: {}", userId, activeEmitters.size());
    }

    /** Entrega por la conexión de ESTE pod. false = este pod no tiene al usuario. */
    public boolean deliver(String userId, String eventId, String payloadJson) {
        SseEmitter emitter = activeEmitters.get(userId);
        if (emitter == null) {
            return false;
        }
        try {
            emitter.send(SseEmitter.event().id(eventId).name("notification").data(payloadJson));
            log.info("Evento SSE enviado a userId={} para notificacion={}", userId, eventId);
            return true;
        } catch (IOException ex) {
            log.warn("Conexion SSE muerta para userId={}: {}", userId, ex.getMessage());
            removeEmitter(userId);
            return false;
        }
    }

    @Scheduled(fixedRateString = "${notification.web.heartbeat-ms:25000}")
    void heartbeat() {
        activeEmitters.forEach((userId, emitter) -> {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (IOException ex) {
                log.info("Heartbeat fallido para userId={}: conexion retirada", userId);
                removeEmitter(userId);
            }
        });
    }
}
```

`WebSseNotificationOutAdapter` queda como entrega **local** del port (se recablea en Task 12 con la condición de fanout):
```java
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "local", matchIfMissing = true)
public class WebSseNotificationOutAdapter implements WebNotificationOutPort {

    private final LocalSseEmitterRegistry registry;

    @Override
    public boolean push(Notification notification) {
        NotificationChannel.Web webChannel = (NotificationChannel.Web) notification.getChannel();
        boolean delivered = registry.deliver(webChannel.userId(),
                notification.getId().toString(), SseEventPayloads.of(notification));
        if (!delivered) {
            log.debug("No hay emitter SSE activo para userId={}. Notificacion {} pendiente de catch-up.",
                    webChannel.userId(), notification.getId());
        }
        return delivered;
    }
}
```

**Ojo:** el controller REST inyecta `SseEmitterRegistryPort` — antes lo implementaba el adapter, ahora el registro. Comprobar que solo hay UN bean implementándolo (el registro) o el arranque fallará por ambigüedad. Habilitar `@EnableScheduling` si el boot de notification-ms no lo tiene ya (buscar `@EnableScheduling` en `arqui-notification-ms-boot`; añadirlo en una config si falta).

Cambiar también el timeout del stream en `NotificationRestController`: `SSE_TIMEOUT_MS = 0L` (sin timeout de servidor; las conexiones muertas las retira el heartbeat y el cliente reconecta solo). Actualizar el javadoc obsoleto de la clase que menciona un `SseController` que ya no existe.

- [ ] **Step 10.4: Verificar** — `./mvnw test -pl arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels` → PASS.

- [ ] **Step 10.5: Commit** — `git commit -m "feat(notification-ms): registro local de emitters con heartbeat SSE"`.

### Task 11: Catch-up de no leídas al abrir el stream

**Files:**
- Modify: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-rest/src/main/java/com/empresa/notification/rest/controller/NotificationRestController.java` (streamNotifications ~130)

- [ ] **Step 11.1: Implementar** — tras registrar el emitter, consultar las WEB no leídas (status SENT) del usuario con `ListNotificationsUseCase` (ya inyectado) y empujarlas por el emitter recién abierto (sse-multipod-fanout §6). El `id` del evento SSE permite deduplicar en cliente.

```java
// Catch-up (fase 5, sse-multipod-fanout §6): lo generado mientras estaba
// desconectado vive en Postgres como SENT; se le empuja al reconectar.
var pending = listNotificationsUseCase.list(new ListNotificationsQuery(
        new UserId(xUserId), "WEB", "SENT", 0, 50));
for (var n : pending.items()) {
    try {
        emitter.send(SseEmitter.event()
                .id(n.getId().toString())
                .name("notification")
                .data(SseEventPayloads.of(n)));
    } catch (IOException ex) {
        log.warn("Catch-up SSE interrumpido para userId={}: {}", userId, ex.getMessage());
        break;
    }
}
```

> Ajustar a la firma real de `ListNotificationsQuery`/`NotificationPage` (leerlas antes; los nombres de campos pueden diferir). `SseEventPayloads` vive en el módulo channels: si rest no depende de channels, mover `SseEventPayloads` a un lugar común o duplicar el builder en rest — decidir al implementar mirando el pom (preferible: moverlo al módulo rest no, mejor que el catch-up lo haga el registro local vía un método `catchUp(userId, List<Notification>)` si las dependencias lo piden; elegir lo que no invierta dependencias entre módulos de infra).

- [ ] **Step 11.2: Verificar** — `./mvnw test` del micro → verde. La verificación funcional real es E2E (Task 19).

- [ ] **Step 11.3: Commit** — `git commit -m "feat(notification-ms): catch-up de notificaciones web no leídas al abrir el stream SSE"`.

### Task 12: Fanout Redis Pub/Sub

**Files:**
- Modify: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/pom.xml` (añadir `spring-boot-starter-data-redis`)
- Create: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/com/empresa/notification/channels/web/RedisPublishingWebAdapter.java`
- Create: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/com/empresa/notification/channels/web/RedisWebNotificationListener.java`
- Create: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/main/java/com/empresa/notification/channels/web/RedisFanoutConfig.java`
- Modify: `arqui-notification-ms/arqui-notification-ms-boot/src/main/resources/application.yml` y `application-local.yml`
- Modify: yaml de test del boot (excluir `RedisAutoConfiguration` + `notification.web.fanout: local`, igual que hace catalog en su test yaml)
- Test: `arqui-notification-ms/arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-channels/src/test/java/com/empresa/notification/channels/web/RedisPublishingWebAdapterTest.java` y `RedisWebNotificationListenerTest.java`

- [ ] **Step 12.1: Tests que fallan**

```java
@Test
void pushPublicaEnElCanalRedis() {
    var redisTemplate = mock(StringRedisTemplate.class);
    var adapter = new RedisPublishingWebAdapter(redisTemplate, "web-notifications");

    boolean result = adapter.push(notificacionWeb());

    assertThat(result).isTrue(); // true = publicado (la entrega la decide el pod que tenga la conexión)
    verify(redisTemplate).convertAndSend(eq("web-notifications"), argThat((String msg) ->
            msg.contains("\"userId\"") && msg.contains("\"payload\"")));
}

@Test
void elListenerEntregaSoloSiEstePodTieneLaConexion() {
    var registry = mock(LocalSseEmitterRegistry.class);
    var listener = new RedisWebNotificationListener(registry);

    listener.onMessage(new DefaultMessage("web-notifications".getBytes(),
            "{\"userId\":\"u1\",\"eventId\":\"n1\",\"payload\":\"{}\"}".getBytes()), null);

    verify(registry).deliver("u1", "n1", "{}");
}
```

- [ ] **Step 12.2: Verificar que fallan** (no compilan).

- [ ] **Step 12.3: Implementar**

Mensaje del canal: JSON `{userId, eventId, payload}` (payload = el JSON del evento SSE ya construido). Serializar con el `JsonMapper` de Jackson 3 a mano, como el resto del micro.

`RedisPublishingWebAdapter.java`:
```java
/**
 * WebNotificationOutPort para multi-pod (fase 5, sse-multipod-fanout §5): el push NO
 * busca la conexión local — publica en Redis Pub/Sub y TODOS los pods lo reciben;
 * entrega el que tenga la conexión. true = publicado (fire-and-forget: la durabilidad
 * la pone Postgres, no este canal).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "redis")
public class RedisPublishingWebAdapter implements WebNotificationOutPort {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final StringRedisTemplate redisTemplate;
    private final String channel;

    public RedisPublishingWebAdapter(StringRedisTemplate redisTemplate,
                                     @Value("${notification.web.redis-channel:web-notifications}") String channel) {
        this.redisTemplate = redisTemplate;
        this.channel = channel;
    }

    @Override
    public boolean push(Notification notification) {
        NotificationChannel.Web webChannel = (NotificationChannel.Web) notification.getChannel();
        ObjectNode message = MAPPER.createObjectNode();
        message.put("userId", webChannel.userId());
        message.put("eventId", notification.getId().toString());
        message.put("payload", SseEventPayloads.of(notification));
        redisTemplate.convertAndSend(channel, MAPPER.writeValueAsString(message));
        log.debug("Notificacion {} publicada en Redis para userId={}", notification.getId(), webChannel.userId());
        return true;
    }
}
```

`RedisWebNotificationListener.java`:
```java
/** Suscriptor del canal de fanout: entrega SOLO si este pod tiene la conexión (§5). */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "redis")
public class RedisWebNotificationListener implements MessageListener {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final LocalSseEmitterRegistry registry;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        JsonNode node = MAPPER.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
        registry.deliver(
                node.path("userId").asString(),
                node.path("eventId").asString(),
                node.path("payload").asString());
    }
}
```

`RedisFanoutConfig.java`:
```java
@Configuration
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "redis")
public class RedisFanoutConfig {

    @Bean
    RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            RedisWebNotificationListener listener,
            @Value("${notification.web.redis-channel:web-notifications}") String channel) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(listener, new ChannelTopic(channel));
        return container;
    }
}
```

`application.yml` (bloque `notification`):
```yaml
notification:
  web:
    # redis = fanout multi-pod (sse-multipod-fanout §5); local = un solo pod / tests
    fanout: ${NOTIFICATION_WEB_FANOUT:redis}
    redis-channel: web-notifications
    heartbeat-ms: 25000
```

`application-local.yml`: `spring.data.redis.host: ${REDIS_HOST:localhost}` y `port: ${REDIS_PORT:6379}` (el compose ya publica `6379`). En el yaml de test del boot: `notification.web.fanout: local` + `spring.autoconfigure.exclude: org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration` (patrón de catalog). Si los ITs del boot arrancan el contexto completo, verificar que arrancan en verde con fanout local.

- [ ] **Step 12.4: Verificar** — `./mvnw test` del micro completo → verde.

- [ ] **Step 12.5: Commit** — `git commit -m "feat(notification-ms): fanout Redis Pub/Sub del canal web (multi-pod)"`.

### Task 13: Actualizar el doc de diseño

**Files:**
- Modify: `arqui-notification-ms/docs/sse-multipod-fanout.md` (cabecera de estado)

- [ ] **Step 13.1:** Cambiar `> **Estado:** Propuesta …` por `> **Estado:** Implementado en fase 5 (2026-07-xx) — salvo la ingesta Kafka (§4), que sigue siendo futura. Fanout conmutable con notification.web.fanout=redis|local.` Añadir una línea si la implementación divergió en algo más.

- [ ] **Step 13.2: Commit** — `git commit -m "docs(notification-ms): sse-multipod-fanout pasa de propuesta a implementado (fase 5)"`.

---

## Chunk 4 — arqui-web (React): campanita + toasts en tiempo real

### Task 14: API de notificaciones en el paquete shared

**Files:**
- Create: `arqui-web/packages/shared/src/api/notifications.api.ts`
- Create: `arqui-web/packages/shared/src/types/notification.types.ts`
- Modify: el barrel de exports de `arqui-web/packages/shared/src/` (localizar `index.ts` y seguir su patrón)

- [ ] **Step 14.1: Tipos** (`notification.types.ts`) — reflejo del `NotificationResponse` del OpenAPI de notification-ms:

```ts
export type NotificationStatus = 'PENDING' | 'SENT' | 'FAILED' | 'READ';

export interface AppNotification {
  id: string;
  userId: string;
  channel: 'EMAIL' | 'SMS' | 'WEB';
  priority: 'CRITICAL' | 'HIGH' | 'NORMAL' | 'LOW';
  status: NotificationStatus;
  subject: string | null;
  body: string;
  createdAt: string;
}

export interface NotificationPage {
  items: AppNotification[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** Payload del evento SSE `notification` (lo construye SseEventPayloads en el micro). */
export interface NotificationEvent {
  id: string;
  userId: string;
  channel: string;
  priority: string;
  subject: string;
  body: string;
}
```

> Contrastar los nombres de campos con `NotificationResponse`/`NotificationPageResponse` del YAML (`arqui-notification-ms/.../openapi/notification-api.yaml`) antes de darlos por buenos.

- [ ] **Step 14.2: API** (`notifications.api.ts`) — mismo estilo que `orders.api.ts` (axios `api` compartido):

```ts
import api from './axios';
import type { NotificationPage } from '../types/notification.types';

export const notificationsApi = {
  listWebUnread: (userId: string, size = 20) =>
    api
      .get<NotificationPage>('/notifications', {
        params: { userId, channel: 'WEB', status: 'SENT', size },
      })
      .then((r) => r.data),

  markAsRead: (id: string) =>
    api.patch(`/notifications/${id}/read`).then((r) => r.data),
};
```

- [ ] **Step 14.3: Exportar en el barrel, y verificar** — `cd arqui-web && npm run type-check` → verde.

- [ ] **Step 14.4: Commit** — `git commit -m "feat(web): API de notificaciones en el paquete shared"`.

### Task 15: Hook del stream SSE

**Files:**
- Modify: `arqui-web/apps/web/package.json` (añadir `@microsoft/fetch-event-source`)
- Create: `arqui-web/apps/web/src/features/notifications/hooks/useNotificationStream.ts`

- [ ] **Step 15.1: Dependencia** — `cd arqui-web && npm install @microsoft/fetch-event-source -w @arqui/web` (EventSource nativo no envía `Authorization`; el gateway exige JWT).

- [ ] **Step 15.2: Implementar el hook**

```ts
import { useAuthStore, selectIsAuthenticated } from '@arqui/shared';
import { fetchEventSource } from '@microsoft/fetch-event-source';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { toast } from 'sonner';
import type { NotificationEvent } from '@arqui/shared';

/**
 * Abre el stream SSE de notificaciones (vía gateway: /api/notifications/stream) mientras
 * haya sesión. El gateway valida el JWT e inyecta x-user-id: aquí solo viaja Authorization.
 * Cada evento `notification` → toast + invalidación de la lista de la campanita.
 * fetchEventSource reconecta solo; el catch-up del servidor repone lo perdido y el `id`
 * del evento permite deduplicar.
 */
export function useNotificationStream() {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const queryClient = useQueryClient();

  useEffect(() => {
    if (!isAuthenticated) return;

    const controller = new AbortController();
    const seen = new Set<string>();

    fetchEventSource(`${import.meta.env.VITE_API_BASE_URL}/notifications/stream`, {
      headers: { Authorization: `Bearer ${localStorage.getItem('token')}` },
      signal: controller.signal,
      openWhenHidden: true, // la campanita debe seguir viva en pestañas en background
      onmessage: (ev) => {
        if (ev.event !== 'notification' || !ev.data) return;
        const notification = JSON.parse(ev.data) as NotificationEvent;
        if (seen.has(notification.id)) return; // catch-up + live pueden solapar
        seen.add(notification.id);
        toast.info(notification.subject || 'Notificación', {
          description: notification.body,
        });
        queryClient.invalidateQueries({ queryKey: ['notifications'] });
      },
      onerror: () => {
        // devolver undefined → fetchEventSource aplica su retry con backoff.
        // Si el token caducó, el retry siguiente releerá localStorage (el interceptor
        // de axios lo refresca con el resto de llamadas de la app).
      },
    });

    return () => controller.abort();
  }, [isAuthenticated, queryClient]);
}
```

> Nota: `headers` se evalúa una vez por llamada a `fetchEventSource`; como el retry interno reutiliza los headers, si el 401 persiste conviene cortar y reabrir. Afinar al implementar si el gateway devuelve 401 tras caducar el token: en `onopen`, si `response.status === 401`, lanzar para forzar cierre y reintentar desde el `useEffect` (p. ej. con un estado `retryKey`). Mantenerlo simple: primera versión con el comportamiento por defecto y ajustar solo si el E2E lo demanda.

- [ ] **Step 15.3: Verificar** — `npm run type-check` y `npm run lint` en `arqui-web` → verde.

- [ ] **Step 15.4: Commit** — `git commit -m "feat(web): hook useNotificationStream (SSE via gateway con JWT)"`.

### Task 16: Campanita en el header + montaje

**Files:**
- Create: `arqui-web/apps/web/src/features/notifications/hooks/useNotifications.ts`
- Create: `arqui-web/apps/web/src/features/notifications/components/notification-bell.tsx`
- Modify: `arqui-web/apps/web/src/components/layout/public-header.tsx`
- Modify: `arqui-web/apps/web/src/routes/__root.tsx` (montar el hook del stream; se autolimita a sesiones autenticadas)

- [ ] **Step 16.1: Hook de lista**

```ts
import { notificationsApi, useAuthStore } from '@arqui/shared';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

export function useUnreadNotifications() {
  const userId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: ['notifications', userId],
    queryFn: () => notificationsApi.listWebUnread(userId!),
    enabled: !!userId,
  });
}

export function useMarkAsRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: notificationsApi.markAsRead,
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  });
}
```

> Verificar el shape real del user en `authStore` (`s.user?.id`) — mirar `packages/shared/src/stores/authStore.ts`.

- [ ] **Step 16.2: Componente campanita** — mismo lenguaje visual que el carrito del header (icono `Bell` de lucide + `Badge`); panel desplegable propio (no hay radix dropdown en las deps):

```tsx
import { Bell } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Badge } from '@/components/ui/badge';
import { useMarkAsRead, useUnreadNotifications } from '../hooks/useNotifications';

export function NotificationBell() {
  const [open, setOpen] = useState(false);
  const panelRef = useRef<HTMLDivElement>(null);
  const { data } = useUnreadNotifications();
  const markAsRead = useMarkAsRead();
  const unread = data?.items ?? [];

  useEffect(() => {
    if (!open) return;
    function onClickOutside(e: MouseEvent) {
      if (panelRef.current && !panelRef.current.contains(e.target as Node)) setOpen(false);
    }
    document.addEventListener('mousedown', onClickOutside);
    return () => document.removeEventListener('mousedown', onClickOutside);
  }, [open]);

  return (
    <div className="relative" ref={panelRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="relative rounded-md p-2 text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
        aria-label="Notificaciones"
      >
        <Bell className="h-5 w-5" />
        {unread.length > 0 && (
          <Badge className="absolute -right-1 -top-1 h-4 min-w-4 justify-center rounded-full px-1 text-[10px]">
            {unread.length}
          </Badge>
        )}
      </button>
      {open && (
        <div className="absolute right-0 top-full z-50 mt-2 w-80 rounded-md border bg-popover p-2 shadow-md">
          {unread.length === 0 ? (
            <p className="px-2 py-4 text-center text-sm text-muted-foreground">
              No tienes notificaciones pendientes
            </p>
          ) : (
            <ul className="max-h-96 overflow-y-auto">
              {unread.map((n) => (
                <li key={n.id}>
                  <button
                    type="button"
                    onClick={() => markAsRead.mutate(n.id)}
                    className="w-full rounded-sm px-2 py-2 text-left hover:bg-accent"
                  >
                    <p className="text-sm font-medium">{n.subject}</p>
                    <p className="text-xs text-muted-foreground">{n.body}</p>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
```

- [ ] **Step 16.3: Montar** — en `public-header.tsx`, dentro del bloque `isAuthenticated`, antes del carrito: `<NotificationBell />`. En `__root.tsx` (o en `_authenticated.tsx`, decidir según dónde viva el header) montar el stream: el hook necesita el `QueryClientProvider`, así que va en un componente hijo del provider — p. ej. crear `NotificationStreamMount` que llama `useNotificationStream()` y devuelve null, y renderizarlo junto a `<Outlet />`.

- [ ] **Step 16.4: Test de componente** — `arqui-web/apps/web/src/features/notifications/components/notification-bell.test.tsx` siguiendo el setup de tests existente en `src/test` (render con QueryClient de test, mock de `notificationsApi`): badge con el count, panel al click, `markAsRead` al pulsar una notificación. `npm run test -w @arqui/web` → verde.

- [ ] **Step 16.5: Verificar** — `npm run build` en `arqui-web` → verde.

- [ ] **Step 16.6: Commit** — `git commit -m "feat(web): campanita de notificaciones y toasts en tiempo real"`.

---

## Chunk 5 — Documentación y verificación E2E

### Task 17: Documentación transversal

**Files:**
- Modify: `docs/messaging-patterns.md` (mapa de tópicos: añadir `OrderShipped v1, OrderDelivered v1` a la flecha de order-ms → `arqui.order.events`, y notification-ms como su consumidor)
- Modify: `arqui-notification-ms/README.md` (fase 5: canal web real, Redis fanout, catch-up; enlazar sse-multipod-fanout.md)
- Modify: `docs/index.md` (entrada del router hacia este plan y el doc de fanout, siguiendo el estilo del índice)
- Modify: `arqui-order-ms/AGENTS.md` o docs del micro **solo si** enumeran los eventos publicados (grep `OrderPaid` para localizar listas que queden obsoletas)

- [ ] **Step 17.1: Aplicar y commitear** — `git commit -m "docs: fase 5 en messaging-patterns, README de notification-ms e índice"`.

### Task 18: Verificación E2E en local

Con la infra del compose levantada (`docker compose up -d` en `docker/` — postgres, redis, kafka, mailpit) y gateway + user-ms + order-ms + notification-ms + web arrancados:

- [ ] **Step 18.1: Stream por el gateway** — login para obtener JWT y abrir el stream:

```bash
TOKEN=$(curl -s http://localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"<usuario semilla>","password":"<pass>"}' | jq -r .accessToken)
curl -N http://localhost:8080/api/notifications/stream -H "Authorization: Bearer $TOKEN"
```
Esperado: conexión abierta, comentarios `:ping` cada ~25 s (verifica heartbeat y que SCG no bufferiza).

- [ ] **Step 18.2: Push directo** — con el stream abierto, en otra terminal, `POST /api/notifications` (canal WEB, userId del token) y comprobar que el evento `notification` aparece en el stream (esto valida el camino Redis: quien publica y quien entrega es el mismo pod, pero pasa por PUBLISH/SUBSCRIBE).

- [ ] **Step 18.3: Flujo de negocio completo en el navegador** — compra en la web React (checkout + pago simulado) → toast "Pedido confirmado"; en el CMS como admin, marcar enviado → toast "Pedido enviado" en la web del comprador sin refrescar; marcar entregado → toast "Pedido entregado". Campanita: contador, listado y marcar como leída.

- [ ] **Step 18.4: Catch-up** — cerrar la pestaña de la web, marcar un hito desde el CMS, reabrir la web → la notificación aparece (toast del catch-up + campanita).

- [ ] **Step 18.5 (opcional, multi-pod real):** segunda instancia de notification-ms en otro puerto (`SERVER_PORT=8092`), stream abierto contra :8082 y `POST /notifications` directo contra :8092 → el evento llega por el stream de :8082. Es la prueba de fuego del fanout.

- [ ] **Step 18.6:** Si todo verde, actualizar el estado en este plan y cerrar con `git commit -m "docs(plan): fase 5 verificada E2E"`.

---

## Fuera de alcance (documentado, no implementado)

- Ingesta Kafka `notifications.inbound` (sse-multipod-fanout §4): sin gatillo aún.
- Push nativo FCM/APNs (§9): solo cuando exista app móvil; sería un canal nuevo aditivo.
- `Last-Event-ID` fino (§6): el catch-up por no leídas basta para la campanita.
- Notificación web de `OrderExpired`: el evento existe, pero avisar de "tu reserva expiró" es decisión de producto pendiente.

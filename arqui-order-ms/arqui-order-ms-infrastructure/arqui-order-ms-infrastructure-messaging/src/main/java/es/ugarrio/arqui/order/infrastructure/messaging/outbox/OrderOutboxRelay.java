package es.ugarrio.arqui.order.infrastructure.messaging.outbox;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Relay del patrón Outbox: poller single-threaded que lee las filas pendientes en orden de
 * publicación (columna monotónica {@code seq}: ni el id ni una fecha ordenan de forma fiable,
 * ver §7.1 del doc de convenciones), publica en arqui.order.events con key = orderId (misma
 * partición → orden por agregado) y marca published_at TRAS el ack del broker. At-least-once:
 * si el proceso cae entre el ack y el UPDATE, la fila se re-publica — los consumidores son
 * idempotentes por driver. Ante un fallo se corta el lote SIN saltar filas: publicar la
 * siguiente rompería el orden por pedido.
 */
@Component
@Slf4j
public class OrderOutboxRelay {

    private static final String PENDING_SQL = """
            SELECT id, aggregate_id, event_type, event_schema_version, payload, occurred_on, traceparent
            FROM outbox
            WHERE published_at IS NULL
            ORDER BY seq
            LIMIT :batchSize
            """;

    private static final String MARK_PUBLISHED_SQL =
            "UPDATE outbox SET published_at = :publishedAt WHERE id = :id";

    /** Nombre del instrumentation scope: identifica en Tempo quién creó el span. */
    private static final String INSTRUMENTATION_SCOPE = "es.ugarrio.arqui.order.outbox";

    record PendingEvent(UUID id, UUID aggregateId, String eventType, int schemaVersion,
                        String payload, Instant occurredOn, String traceparent) {
    }

    private final JdbcClient jdbcClient;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Tracer tracer;
    private final String topic;
    private final int batchSize;

    public OrderOutboxRelay(JdbcClient jdbcClient,
                            KafkaTemplate<String, String> kafkaTemplate,
                            OpenTelemetry openTelemetry,
                            @Value("${order.events.topic}") String topic,
                            @Value("${order.outbox.batch-size:50}") int batchSize) {
        this.jdbcClient = jdbcClient;
        this.kafkaTemplate = kafkaTemplate;
        this.tracer = openTelemetry.getTracer(INSTRUMENTATION_SCOPE);
        this.topic = topic;
        this.batchSize = batchSize;
    }

    /**
     * Cada publicación abre su propio span, y ese span lleva un <b>Span Link</b> al contexto
     * de la petición que escribió el evento (columna {@code traceparent}, changeSet 0017).
     *
     * <p>Link y no parent, deliberadamente: un ciclo publica hasta {@code batchSize} eventos
     * que pueden venir de peticiones distintas — no hay un padre único que elegir —, y colgar
     * el envío de un span cerrado hace minutos convertiría la latencia del waterfall en una
     * mentira (un raíz de 3 minutos del que cuelga un send de 4 ms). Con el link, la compra y
     * la propagación son dos trazas honestas conectadas por una referencia navegable en Tempo.
     *
     * <p>El span de Kafka que crea Spring (observation-enabled) cuelga de este, de modo que el
     * traceparent que viaja en el mensaje — y con el que se enganchan notification-ms y
     * billing-ms — pertenece a la traza del relay, no a la de la compra.
     */
    @Scheduled(fixedDelayString = "${order.outbox.relay-delay-ms:1000}")
    public void relayPending() {
        List<PendingEvent> pending = jdbcClient.sql(PENDING_SQL)
                .param("batchSize", batchSize)
                .query((rs, _) -> new PendingEvent(
                        rs.getObject("id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class),
                        rs.getString("event_type"),
                        rs.getInt("event_schema_version"),
                        rs.getString("payload"),
                        rs.getTimestamp("occurred_on").toInstant(),
                        rs.getString("traceparent")))
                .list();

        for (PendingEvent event : pending) {
            var message = OrderEventJsonMapper.envelope(event.id(), event.eventType(),
                    event.schemaVersion(), event.occurredOn(), event.aggregateId(), event.payload());
            Span span = startPublishSpan(event);
            try (Scope ignored = span.makeCurrent()) {
                kafkaTemplate.send(topic, event.aggregateId().toString(), message)
                        .get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                recordFailure(span, e);
                log.warn("Relay de outbox interrumpido; se reintentará en el siguiente ciclo");
                return;
            } catch (Exception e) {
                recordFailure(span, e);
                log.error("Fallo publicando el evento {} ({}) en '{}'; se corta el lote para preservar el orden",
                        event.id(), event.eventType(), topic, e);
                return;
            } finally {
                span.end();
            }
            jdbcClient.sql(MARK_PUBLISHED_SQL)
                    .param("publishedAt", Timestamp.from(Instant.now()))
                    .param("id", event.id())
                    .update();
            log.debug("Evento {} ({}) publicado en '{}' con key {}",
                    event.id(), event.eventType(), topic, event.aggregateId());
        }
    }

    private Span startPublishSpan(PendingEvent event) {
        var builder = tracer.spanBuilder("outbox publish " + event.eventType())
                .setSpanKind(SpanKind.INTERNAL)
                .setAttribute("messaging.destination.name", topic)
                .setAttribute("messaging.message.id", event.id().toString())
                .setAttribute("order.id", event.aggregateId().toString());

        // Inválido = la fila no guardó traceparent (evento emitido por un job, o anterior al
        // changeSet 0017) o el valor está corrupto. Un link inválido no aporta nada: se omite.
        var linkTarget = OutboxTraceContext.linkTarget(event.traceparent());
        if (linkTarget.isValid()) {
            builder.addLink(linkTarget);
        }
        return builder.startSpan();
    }

    private static void recordFailure(Span span, Exception e) {
        span.recordException(e);
        span.setStatus(StatusCode.ERROR);
    }
}

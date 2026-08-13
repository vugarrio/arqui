package es.ugarrio.arqui.order.infrastructure.messaging.outbox;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.context.propagation.TextMapSetter;

import java.util.HashMap;
import java.util.Map;

/**
 * Serializa el contexto de traza ACTIVO a formato W3C ({@code traceparent}) para guardarlo con
 * la fila de outbox, y lo recupera como {@link SpanContext} para que el relay lo enlace.
 *
 * <p>Por qué hace falta: el contexto de traza vive en un ThreadLocal, y entre el
 * {@code INSERT} (hilo de la petición HTTP) y el {@code send} a Kafka (hilo del poller
 * {@code @Scheduled}) hay un commit de BD y hasta un segundo de espera. Nada del ThreadLocal
 * sobrevive a ese hueco: lo único que cruza es lo que se escribió en la fila.
 *
 * <p>Se baja a la API de OpenTelemetry a propósito: Micrometer Observation no expone Span
 * Links, y el link — no el parent — es la relación correcta aquí (ver el javadoc de
 * {@link OrderOutboxRelay#relayPending()}).
 */
final class OutboxTraceContext {

    private static final W3CTraceContextPropagator W3C = W3CTraceContextPropagator.getInstance();
    private static final String TRACEPARENT = "traceparent";

    private static final TextMapSetter<Map<String, String>> SETTER = (carrier, key, value) -> {
        if (carrier != null) {
            carrier.put(key, value);
        }
    };

    private static final TextMapGetter<Map<String, String>> GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(Map<String, String> carrier) {
            return carrier.keySet();
        }

        @Override
        public String get(Map<String, String> carrier, String key) {
            return carrier == null ? null : carrier.get(key);
        }
    };

    private OutboxTraceContext() {
    }

    /**
     * Traceparent del span activo, o {@code null} si no hay ninguno — caso legítimo: los
     * eventos que emite un job {@code @Scheduled} (expiración de pedidos) nacen sin traza de
     * usuario. El propagador W3C no escribe nada cuando el contexto es inválido, así que el
     * {@code null} sale solo, sin ramas.
     */
    static String capture() {
        Map<String, String> carrier = new HashMap<>(1);
        W3C.inject(Context.current(), carrier, SETTER);
        return carrier.get(TRACEPARENT);
    }

    /**
     * Contexto al que apuntará el link, o {@link SpanContext#getInvalid()} si la fila no
     * guardó traceparent o guardó uno corrupto. El llamante comprueba {@code isValid()}: un
     * link inválido no se añade.
     */
    static SpanContext linkTarget(String traceparent) {
        if (traceparent == null || traceparent.isBlank()) {
            return SpanContext.getInvalid();
        }
        Context extracted = W3C.extract(Context.root(), Map.of(TRACEPARENT, traceparent), GETTER);
        return Span.fromContext(extracted).getSpanContext();
    }
}

package es.ugarrio.arqui.order.infrastructure.messaging.outbox;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.testing.junit5.OpenTelemetryExtension;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El traceparent es lo ÚNICO que cruza el hueco entre el hilo de la petición (que hace el
 * INSERT) y el del poller (que publica). Si el round-trip pierde el traceId, el link del
 * relay apunta a la nada y la correlación se rompe en silencio: nada falla, solo desaparece
 * el enlace en Tempo. De ahí que se teste el formato exacto, no solo que "no sea null".
 */
class OutboxTraceContextTest {

    @RegisterExtension
    static final OpenTelemetryExtension OTEL = OpenTelemetryExtension.create();

    @Test
    @DisplayName("captura el contexto activo en formato W3C: 00-{traceId}-{spanId}-{flags}")
    void capturesActiveContextAsW3CTraceparent() {
        Span span = OTEL.getOpenTelemetry().getTracer("test").spanBuilder("compra").startSpan();
        String traceparent;
        try (Scope ignored = span.makeCurrent()) {
            traceparent = OutboxTraceContext.capture();
        } finally {
            span.end();
        }

        assertThat(traceparent)
                .isNotNull()
                .hasSize(55)
                .isEqualTo("00-" + span.getSpanContext().getTraceId()
                        + "-" + span.getSpanContext().getSpanId()
                        + "-" + span.getSpanContext().getTraceFlags().asHex());
    }

    @Test
    @DisplayName("sin span activo devuelve null: el evento de un job @Scheduled no tiene traza de usuario")
    void capturesNullWithoutActiveSpan() {
        assertThat(OutboxTraceContext.capture()).isNull();
    }

    @Test
    @DisplayName("el round-trip conserva traceId y spanId: el link apunta a la petición original")
    void roundTripKeepsTraceAndSpanId() {
        Span span = OTEL.getOpenTelemetry().getTracer("test").spanBuilder("compra").startSpan();
        String traceparent;
        try (Scope ignored = span.makeCurrent()) {
            traceparent = OutboxTraceContext.capture();
        } finally {
            span.end();
        }

        var linkTarget = OutboxTraceContext.linkTarget(traceparent);

        assertThat(linkTarget.isValid()).isTrue();
        assertThat(linkTarget.getTraceId()).isEqualTo(span.getSpanContext().getTraceId());
        assertThat(linkTarget.getSpanId()).isEqualTo(span.getSpanContext().getSpanId());
    }

    @Test
    @DisplayName("un traceparent ausente o corrupto da contexto inválido, no una excepción")
    void invalidTraceparentYieldsInvalidContextInsteadOfThrowing() {
        // Las filas anteriores al changeSet 0017 tienen NULL; el relay debe seguir publicando
        // sin link en vez de romper el lote entero por un dato de observabilidad.
        assertThat(OutboxTraceContext.linkTarget(null).isValid()).isFalse();
        assertThat(OutboxTraceContext.linkTarget("").isValid()).isFalse();
        assertThat(OutboxTraceContext.linkTarget("   ").isValid()).isFalse();
        assertThat(OutboxTraceContext.linkTarget("no-es-un-traceparent").isValid()).isFalse();
    }
}

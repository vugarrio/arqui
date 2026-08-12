package es.ugarrio.arqui.gateway.filter;

import io.micrometer.tracing.handler.TracingObservationHandler;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Devuelve al cliente el traceId real de la petición en `X-Trace-Id`: ante un
 * error, ese id localiza la petición completa en los logs del sistema.
 *
 * El id sale del span del tracer (Micrometer Tracing + OTel), no se genera a
 * mano: la observación del servidor arranca antes de la cadena de WebFilters,
 * así que cuando corre este filtro el span ya existe — unido al `traceparent`
 * entrante si lo hay, o raíz de una traza nueva si no. La propagación aguas
 * abajo también es del tracer: Spring Cloud Gateway inyecta `traceparent` en
 * la petición proxificada con el contexto del span (un traceparent puesto a
 * mano aquí sería pisado por esa inyección — por eso ya no se hace).
 *
 * Se fija la cabecera a la entrada (las cabeceras son mutables hasta el
 * commit) y el filtro va el primero: también los 401 del edge la llevan.
 * Si el tracer está desactivado (management.tracing.export/enabled) la
 * cabecera simplemente no se emite: sin tracer no hay traza que correlacionar.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdResponseFilter implements WebFilter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        currentTraceId(exchange).ifPresent(traceId ->
                exchange.getResponse().getHeaders().set(TRACE_ID_HEADER, traceId));
        return chain.filter(exchange);
    }

    private static Optional<String> currentTraceId(ServerWebExchange exchange) {
        return ServerRequestObservationContext.findCurrent(exchange.getAttributes())
                .map(context -> context.<TracingObservationHandler.TracingContext>get(
                        TracingObservationHandler.TracingContext.class))
                .map(tracingContext -> tracingContext.getSpan())
                .map(span -> span.context().traceId());
    }
}

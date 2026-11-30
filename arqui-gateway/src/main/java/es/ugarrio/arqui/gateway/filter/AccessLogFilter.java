package es.ugarrio.arqui.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

import java.time.Duration;

/**
 * Access log del edge: una línea INFO por petición, escrita al terminar el
 * exchange, con método, path, status y latencia. Es el registro de auditoría
 * del gateway — activo en TODOS los perfiles, también producción; el traceId
 * del MDC la correlaciona con la traza completa.
 *
 * Va justo después de {@link TraceIdResponseFilter} y antes de la cadena de
 * seguridad: también quedan registrados los 401 del edge y las peticiones que
 * no casan con ninguna ruta. Si el cliente corta antes de la respuesta, la
 * línea sale con `(cancelada)` y el status que hubiera en ese momento.
 *
 * NO loguea cabeceras ni cuerpo: por el edge pasan Authorization y datos de
 * usuario. La query sí se incluye (formato access-log estándar); ninguna API
 * del sistema lleva secretos en query params — mantener ese invariante.
 *
 * SÍ incluye el userId en el MDC cuando la petición va autenticada, para que el
 * bloque de correlación del patrón lo muestre y el appender OTel lo exporte a Loki
 * como atributo filtrable. No es una cabecera del cliente: sale del `sub` del JWT
 * que el propio gateway validó ({@link UserIdPropagationFilter}), así que es un
 * identificador verificado, no un valor que el cliente pueda elegir. En peticiones
 * anónimas (`/actuator/**`, `/api/auth/**`, 401 del edge) el hueco queda vacío.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class AccessLogFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessLogFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        long startNanos = System.nanoTime();
        return chain.filter(exchange)
                .doFinally(signal -> logAccess(exchange, signal, startNanos));
    }

    private static void logAccess(ServerWebExchange exchange, SignalType signal, long startNanos) {
        ServerHttpRequest request = exchange.getRequest();
        String query = request.getURI().getRawQuery();
        HttpStatusCode status = exchange.getResponse().getStatusCode();
        long millis = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();

        // El MDC es thread-local y Reactor REUTILIZA hilos: sin el finally, el userId de
        // esta petición contaminaría la siguiente que caiga en el mismo hilo. El remove
        // va incondicional a propósito (es idempotente): limpia también cualquier resto.
        Object userId = exchange.getAttributes().get(UserIdPropagationFilter.USER_ID_ATTRIBUTE);
        if (userId != null) {
            MDC.put(UserIdPropagationFilter.USER_ID_HEADER, userId.toString());
        }
        try {
            log.info("{} {}{} {} {}ms{}",
                    request.getMethod(),
                    request.getURI().getRawPath(),
                    query == null ? "" : "?" + query,
                    status == null ? "-" : status.value(),
                    millis,
                    signal == SignalType.CANCEL ? " (cancelada)" : "");
        } finally {
            MDC.remove(UserIdPropagationFilter.USER_ID_HEADER);
        }
    }
}

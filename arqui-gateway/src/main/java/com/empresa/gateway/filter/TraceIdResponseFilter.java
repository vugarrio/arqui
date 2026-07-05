package com.empresa.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trazabilidad determinista en el edge, independiente del tracer:
 *
 * 1. Si la petición trae `traceparent` (W3C Trace Context), se respeta.
 * 2. Si no, el gateway genera uno y lo inyecta en la petición que viaja a los
 *    micros — cuyos tracers (Micrometer) se unen a esa traza, de modo que el
 *    mismo traceId aparece en los logs de todos los saltos.
 * 3. En ambos casos el traceId vuelve al cliente en `X-Trace-Id`: ante un
 *    error, ese id localiza la petición completa en los logs del sistema.
 *
 * Se fija la cabecera a la entrada (las cabeceras son mutables hasta el
 * commit) y el filtro va el primero: también los 401 del edge la llevan.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdResponseFilter implements WebFilter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    private static final String TRACEPARENT_HEADER = "traceparent";
    private static final Pattern TRACEPARENT_PATTERN =
            Pattern.compile("^[0-9a-f]{2}-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(TRACEPARENT_HEADER);
        String traceId = extractTraceId(incoming);

        ServerWebExchange effective = exchange;
        if (traceId == null) {
            traceId = randomHex(32);
            String traceparent = "00-" + traceId + "-" + randomHex(16) + "-01";
            ServerHttpRequest mutated = exchange.getRequest().mutate()
                    .header(TRACEPARENT_HEADER, traceparent)
                    .build();
            effective = exchange.mutate().request(mutated).build();
        }

        effective.getResponse().getHeaders().set(TRACE_ID_HEADER, traceId);
        return chain.filter(effective);
    }

    private static String extractTraceId(String traceparent) {
        if (traceparent == null) {
            return null;
        }
        Matcher matcher = TRACEPARENT_PATTERN.matcher(traceparent);
        return matcher.matches() ? matcher.group(1) : null;
    }

    private static String randomHex(int chars) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        StringBuilder sb = new StringBuilder(chars);
        while (sb.length() < chars) {
            sb.append(Long.toHexString(random.nextLong() | Long.MIN_VALUE));
        }
        return sb.substring(0, chars);
    }
}

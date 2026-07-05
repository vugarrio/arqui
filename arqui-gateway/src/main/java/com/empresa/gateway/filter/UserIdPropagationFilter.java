package com.empresa.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Propaga la identidad verificada a los micros: pone en la petición proxificada
 * la cabecera `x-user-id` con el sub del JWT que el propio gateway acaba de
 * validar (UUID del usuario). Los micros la vuelcan a sus logs vía Micrometer
 * Baggage (correlation fields) — sin código en ellos.
 *
 * La cabecera entrante se elimina SIEMPRE, haya o no usuario autenticado: el
 * cliente no puede elegir su identidad. Solo este filtro la escribe, y solo
 * desde el token. (El tráfico directo a los micros sin pasar por el gateway
 * queda sin userId en logs — trade-off aceptado hasta el cutover de fase 1;
 * ver docs/conventions.md#logging.)
 *
 * Corre después de la cadena de seguridad (LOWEST_PRECEDENCE): el principal
 * ya está resuelto y los 401 nunca llegan a los micros.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class UserIdPropagationFilter implements WebFilter {

    public static final String USER_ID_HEADER = "x-user-id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return exchange.getPrincipal()
                .filter(Authentication.class::isInstance)
                .cast(Authentication.class)
                .filter(Authentication::isAuthenticated)
                .map(Authentication::getName)
                .defaultIfEmpty("")
                .flatMap(userId -> {
                    ServerHttpRequest mutated = exchange.getRequest().mutate()
                            .headers(headers -> {
                                headers.remove(USER_ID_HEADER);
                                if (!userId.isEmpty()) {
                                    headers.set(USER_ID_HEADER, userId);
                                }
                            })
                            .build();
                    return chain.filter(exchange.mutate().request(mutated).build());
                });
    }
}

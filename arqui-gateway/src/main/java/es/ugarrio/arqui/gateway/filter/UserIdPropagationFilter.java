package es.ugarrio.arqui.gateway.filter;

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
 * DESDE LA FASE 6 esta cabecera es SOLO trazabilidad/debug: los micros derivan
 * la identidad del `sub` de su propia validación JWT (arqui-security-starter,
 * CurrentUser) y la ignoran como fuente de verdad. El filtro NO se borra: seguir
 * limpiando la cabecera entrante es defensa en profundidad (el cliente no puede
 * inyectarla), y los logs conservan el userId sin código en los micros.
 *
 * La cabecera entrante se elimina SIEMPRE, haya o no usuario autenticado: el
 * cliente no puede elegir su identidad. Solo este filtro la escribe, y solo
 * desde el token.
 *
 * Corre después de la cadena de seguridad (LOWEST_PRECEDENCE): el principal
 * ya está resuelto y los 401 nunca llegan a los micros.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class UserIdPropagationFilter implements WebFilter {

    public static final String USER_ID_HEADER = "x-user-id";

    /**
     * Atributo del exchange con el userId ya resuelto. Existe porque
     * {@link AccessLogFilter} necesita el usuario en su {@code doFinally}, y ahí no se
     * puede resolver {@code exchange.getPrincipal()}: devuelve un {@code Mono} y el
     * callback es síncrono. Este filtro ya lo tiene resuelto y corre ANTES (es más
     * interno: LOWEST_PRECEDENCE frente al HIGHEST_PRECEDENCE+1 del access log), así
     * que cuando el doFinally se ejecuta el atributo ya está puesto.
     */
    public static final String USER_ID_ATTRIBUTE = UserIdPropagationFilter.class.getName() + ".userId";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return exchange.getPrincipal()
                .filter(Authentication.class::isInstance)
                .cast(Authentication.class)
                .filter(Authentication::isAuthenticated)
                .map(Authentication::getName)
                .defaultIfEmpty("")
                .flatMap(userId -> {
                    if (!userId.isEmpty()) {
                        exchange.getAttributes().put(USER_ID_ATTRIBUTE, userId);
                    }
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

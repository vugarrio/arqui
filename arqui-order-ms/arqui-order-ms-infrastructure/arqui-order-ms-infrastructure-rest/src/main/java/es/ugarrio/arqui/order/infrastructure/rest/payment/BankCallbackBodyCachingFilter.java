package es.ugarrio.arqui.order.infrastructure.rest.payment;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Cachea el body crudo SOLO del callback del banco para poder verificar el HMAC sobre los
 * bytes exactos que el banco firmó (diseño §5): el controller no puede leer el InputStream
 * después de que Spring lo consuma para el binding del DTO. Se limita a la ruta del callback
 * para no penalizar el resto del tráfico.
 */
@Component
@Order(1)
public class BankCallbackBodyCachingFilter extends OncePerRequestFilter {

    private static final String CALLBACK_PATH = "/api/payments/bank-callback";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (CALLBACK_PATH.equals(request.getRequestURI())) {
            filterChain.doFilter(new CachedBodyHttpServletRequest(request), response);
        } else {
            filterChain.doFilter(request, response);
        }
    }
}

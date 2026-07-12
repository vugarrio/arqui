package com.empresa.notification.messaging.userdirectory;

import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.UserDirectoryOutPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Resolucion userId → email contra user-ms (design-fase3 D-F3-3). Trafico interno
 * servicio-a-servicio: va DIRECTO a user-ms (:8081), no por el gateway.
 *
 * Identidad interina hasta OAuth2 (fase 5): cuenta de servicio (svc-notification) con
 * POST /auth/login; el token (~15 min de vida) se cachea y ante 401 se re-loguea UNA vez.
 * Cuando llegue client-credentials, cambia este adapter y nada mas.
 *
 * Semantica de fallos: 404 = usuario inexistente → Optional.empty() (no-entregable
 * definitivo). Cualquier otro fallo (user-ms caido, timeout, login rechazado) = excepcion
 * → el consumer reintenta con backoff y acaba en DLQ (el evento no se pierde).
 */
@Slf4j
@Component
public class UserDirectoryOutAdapter implements UserDirectoryOutPort {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final RestClient restClient;
    private final String serviceAccountEmail;
    private final String serviceAccountPassword;
    private final AtomicReference<String> cachedToken = new AtomicReference<>();

    public UserDirectoryOutAdapter(
            RestClient.Builder restClientBuilder,
            @Value("${notification.user-directory.base-url:http://localhost:8081}") String baseUrl,
            @Value("${notification.user-directory.service-account.email}") String serviceAccountEmail,
            @Value("${notification.user-directory.service-account.password}") String serviceAccountPassword) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.serviceAccountEmail = serviceAccountEmail;
        this.serviceAccountPassword = serviceAccountPassword;
    }

    @Override
    public Optional<RecipientContact> emailOf(UserId userId) {
        try {
            return fetchEmail(userId, token());
        } catch (HttpClientErrorException.Unauthorized ex) {
            // Token caducado (viven ~15 min): re-login UNA vez y reintento.
            log.debug("Token de servicio caducado: re-login contra user-ms");
            cachedToken.set(null);
            return fetchEmail(userId, token());
        }
    }

    private Optional<RecipientContact> fetchEmail(UserId userId, String token) {
        try {
            String body = restClient.get()
                    .uri("/users/{id}", userId.id())
                    .header("Authorization", "Bearer " + token)
                    .retrieve()
                    .body(String.class);
            JsonNode root = MAPPER.readTree(body);
            return Optional.of(new RecipientContact(root.path("email").asString()));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        }
    }

    private String token() {
        String token = cachedToken.get();
        if (token != null) {
            return token;
        }
        String response = restClient.post()
                .uri("/auth/login")
                .header("Content-Type", "application/json")
                .body(Map.of("email", serviceAccountEmail, "password", serviceAccountPassword))
                .retrieve()
                .body(String.class);
        String fresh = MAPPER.readTree(response).path("token").asString();
        if (fresh == null || fresh.isBlank()) {
            throw new IllegalStateException("Login de la cuenta de servicio contra user-ms sin token en la respuesta");
        }
        cachedToken.set(fresh);
        log.debug("Cuenta de servicio autenticada contra user-ms");
        return fresh;
    }
}

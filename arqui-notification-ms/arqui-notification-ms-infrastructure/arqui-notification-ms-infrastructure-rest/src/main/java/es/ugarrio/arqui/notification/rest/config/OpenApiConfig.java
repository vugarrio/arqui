package es.ugarrio.arqui.notification.rest.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Notification Service API",
                version = "1.0.0",
                description = "Envío, consulta y gestión de notificaciones multicanal (Email, SMS, Web SSE)"
        )
)
public class OpenApiConfig {
}

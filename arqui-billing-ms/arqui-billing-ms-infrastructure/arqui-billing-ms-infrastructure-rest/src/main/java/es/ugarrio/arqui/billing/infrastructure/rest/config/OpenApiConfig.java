package es.ugarrio.arqui.billing.infrastructure.rest.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Billing API",
                version = "1.0.0",
                description = "Facturación de la tienda, solo lectura"
        )
)
public class OpenApiConfig {
}

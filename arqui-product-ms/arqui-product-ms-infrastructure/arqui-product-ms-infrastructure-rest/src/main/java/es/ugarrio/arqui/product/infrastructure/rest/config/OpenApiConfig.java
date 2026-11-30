package es.ugarrio.arqui.product.infrastructure.rest.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Product Microservice API",
                version = "1.0.0",
                description = "Catálogo de productos: gestión CMS y consulta pública de publicados"
        )
)
public class OpenApiConfig {
}

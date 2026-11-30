package es.ugarrio.arqui.order.infrastructure.rest.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Order Microservice API",
                version = "1.0.0",
                description = "Carrito, checkout, pedidos, pago, stock y cupones"
        )
)
public class OpenApiConfig {
}

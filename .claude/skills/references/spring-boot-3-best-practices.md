---
description: Reglas y configuraciones base para microservicios con Spring Boot 3 distribuidos.
---

# Spring Boot 3.x - Reglas Base (ARCH-21)

Esta skill define cómo debe configurarse y utilizarse Spring Boot 3.x en los módulos `infrastructure` y `boot`.

## 1. Módulo `boot` vs `infrastructure`
- `@SpringBootApplication` y el `application.yml` viven **exclusivamente** en el módulo `boot`.
- `infrastructure` contiene las implementaciones técnicas (JPA, RestTemplate/WebClient, KafkaListeners) y los `@Configuration` o `@Component` que Spring inyectará.

## 2. Configuración Recomendada (application.yml)
Todos los servicios deben incluir Actuator y observabilidad básica.

```yaml
spring:
  application:
    name: mi-servicio-ms
  threads:
    virtual:
      enabled: true   # <--- Clave en Java 21
  lifecycle:
    timeout-per-shutdown-phase: 20s # Graceful shutdown en Kubernetes

server:
  port: 8080
  shutdown: graceful

management:
  endpoints:
    web:
      exposure:
        include: health, info, prometheus, metrics
  endpoint:
    health:
      probes:
        enabled: true
      show-details: always
  metrics:
    tags:
      application: ${spring.application.name}

# Obligatorio si se usa RestClient o RestTemplate para trazabilidad distribuida (W3C)
management.tracing.sampling.probability: 0.1 # En prod, ajustar el muestreo
```

## 3. Clientes HTTP: RestClient (Spring Boot 3.2+)
En lugar de `RestTemplate` (legacy) o `WebClient` (si no usas WebFlux), usa la fluidez sincrónica (pero montada sobre Virtual Threads) del nuevo `RestClient`.

```java
@Configuration
public class RestClientConfig {

    @Bean
    public RestClient externalServiceClient(RestClient.Builder builder) {
        return builder
            .baseUrl("http://external-api:8080")
            // Los interceptores de observabilidad (trazas) se inyectan solos por el Builder
            .build();
    }
}

@Adapter
@RequiredArgsConstructor
public class ExternalApiAdapter implements FetchExternalDataPort {
    private final RestClient restClient;

    @Override
    public ResponseData fetch() {
        return restClient.get()
            .uri("/data/v1")
            .retrieve()
            .body(ResponseData.class);
    }
}
```

## 4. Dependencias Peligrosas (Anti-patterns)
- Evitar `spring-boot-starter-data-rest`: Acopla el modelo de base de datos a la interfaz pública automáticamente. Destruye la arquitectura hexagonal.
- Evitar `@Transactional` en los UseCases del Dominio (`application`). Las transacciones son un detalle de la infraestructura. El inicio/fin transaccional debe manejarse en el propio adaptador (Service en `infrastructure`) que actúe de orquestador o facade del use case, o a través de interfaces declarativas.

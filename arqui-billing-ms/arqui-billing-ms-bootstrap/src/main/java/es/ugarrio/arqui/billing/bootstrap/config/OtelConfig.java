package es.ugarrio.arqui.billing.bootstrap.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Conecta el appender OTel declarado en logback-spring.xml con el SDK que autoconfigura
 * spring-boot-starter-opentelemetry: Boot NO instala appenders de log por si mismo (blog
 * oficial "OpenTelemetry with Spring Boot", Boot 4). Sin este install el appender existe
 * pero no tiene SDK al que entregar los logs y los descarta EN SILENCIO — no hay error que
 * avise (docs/observability.md, gotcha 3).
 *
 * Gemelo del OtelConfig de notification-ms, product-ms, order-ms y user-ms: el install es
 * identico en todos.
 *
 * Con los exports OTLP apagados (capa comun de application.yml) el SDK exporta a la nada:
 * el appender queda inerte y la consola sigue siendo la unica salida — el on/off real de
 * las señales vive en application-local.yml.
 */
@Configuration(proxyBeanMethods = false)
public class OtelConfig {

    @Bean
    InitializingBean otelLogbackAppenderInstaller(OpenTelemetry openTelemetry) {
        return () -> OpenTelemetryAppender.install(openTelemetry);
    }
}

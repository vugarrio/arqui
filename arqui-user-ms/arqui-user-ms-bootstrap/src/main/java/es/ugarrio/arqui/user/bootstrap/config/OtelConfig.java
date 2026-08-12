package es.ugarrio.arqui.user.bootstrap.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Conecta el appender OTel declarado en logback-spring.xml con el SDK que autoconfigura
 * Boot (OpenTelemetryAutoConfiguration): Boot NO instala appenders de log por sí mismo.
 * Sin este install el appender existe pero no tiene SDK al que entregar los logs y los
 * descarta EN SILENCIO — no hay error que te avise (docs/observability.md, gotcha 3).
 *
 * Gemelo del OtelConfig de product-ms: allí el SDK lo trae spring-boot-starter-opentelemetry
 * (Boot 4) y aquí las dependencias sueltas del bootstrap (Boot 3.5), pero el install es idéntico.
 *
 * Con los exports OTLP apagados (capa común de application.yml) el SDK exporta a la nada:
 * el appender queda inerte y la consola sigue siendo la única salida — el on/off real de
 * las señales vive en application-local.yml.
 */
@Configuration(proxyBeanMethods = false)
public class OtelConfig {

    @Bean
    InitializingBean otelLogbackAppenderInstaller(OpenTelemetry openTelemetry) {
        return () -> OpenTelemetryAppender.install(openTelemetry);
    }
}

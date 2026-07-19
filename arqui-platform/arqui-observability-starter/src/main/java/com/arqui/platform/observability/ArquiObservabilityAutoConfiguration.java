package com.arqui.platform.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Observabilidad estándar (fase 6): instala el appender OTel de logback sobre el
 * OpenTelemetry del contexto — Boot NO instala appenders de log por sí mismo y sin
 * este install los logs se descartan EN SILENCIO (docs/observability.md, gotcha 3).
 * Las señales van OFF por defecto (ArquiObservabilityDefaults): cada micro las
 * enciende en su perfil local/cloud.
 */
@AutoConfiguration(after = OpenTelemetrySdkAutoConfiguration.class)
@ConditionalOnClass(OpenTelemetryAppender.class)
public class ArquiObservabilityAutoConfiguration {

    @Bean
    @ConditionalOnBean(OpenTelemetry.class)
    InitializingBean arquiOtelLogbackInstaller(OpenTelemetry openTelemetry) {
        return () -> OpenTelemetryAppender.install(openTelemetry);
    }
}

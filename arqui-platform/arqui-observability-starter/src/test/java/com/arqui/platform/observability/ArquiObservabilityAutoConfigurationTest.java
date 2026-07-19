package com.arqui.platform.observability;

import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ArquiObservabilityAutoConfigurationTest {

    private ApplicationContextRunner contextRunner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ArquiObservabilityAutoConfiguration.class));
    }

    @Test
    void conOpenTelemetryEnElContextoExponeElInstaladorDelAppender() {
        contextRunner().withUserConfiguration(ConOtel.class).run(ctx ->
                assertThat(ctx).hasBean("arquiOtelLogbackInstaller"));
    }

    @Test
    void sinOpenTelemetryNoHayInstalador() {
        contextRunner().run(ctx ->
                assertThat(ctx).doesNotHaveBean("arquiOtelLogbackInstaller"));
    }

    @Test
    void elInstaladorInvocaElInstallSinFallar() {
        contextRunner().withUserConfiguration(ConOtel.class).run(ctx -> {
            InitializingBean installer = ctx.getBean("arquiOtelLogbackInstaller", InitializingBean.class);
            // El install es idempotente sobre el appender estatico de logback; si el
            // wiring estuviera roto (SDK ausente) esto lanzaria
            installer.afterPropertiesSet();
        });
    }

    @Test
    void elInstaladorSeCreaConElOpenTelemetryDeLaAutoconfigDeBoot() {
        // Reproduce el arranque real: el bean OpenTelemetry lo define la autoconfig de
        // Boot, no el usuario. Sin @AutoConfigureAfter, @ConditionalOnBean se evalua
        // antes de que exista y el instalador desaparece EN SILENCIO (logs a la nada).
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ArquiObservabilityAutoConfiguration.class,
                        org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration.class))
                .run(ctx -> assertThat(ctx).hasBean("arquiOtelLogbackInstaller"));
    }

    @Test
    void losDefaultsApaganLasTresSenalesConPrecedenciaMinima() {
        StandardEnvironment env = new StandardEnvironment();

        new ArquiObservabilityDefaults().postProcessEnvironment(env, null);

        assertThat(env.getProperty("management.otlp.metrics.export.enabled")).isEqualTo("false");
        assertThat(env.getProperty("management.tracing.export.enabled")).isEqualTo("false");
        assertThat(env.getProperty("management.logging.export.otlp.enabled")).isEqualTo("false");

        // Un property source del micro (p. ej. su application-local.yml) gana SIEMPRE
        env.getPropertySources().addFirst(new MapPropertySource("micro-local",
                Map.of("management.tracing.export.enabled", "true")));
        assertThat(env.getProperty("management.tracing.export.enabled")).isEqualTo("true");
    }

    @Configuration(proxyBeanMethods = false)
    static class ConOtel {
        @Bean
        OpenTelemetry openTelemetry() {
            return OpenTelemetry.noop();
        }
    }
}

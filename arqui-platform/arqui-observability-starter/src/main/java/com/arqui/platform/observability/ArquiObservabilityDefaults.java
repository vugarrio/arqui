package com.arqui.platform.observability;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * Defaults seguros para tests/CI: exports OFF salvo que el micro diga lo contrario.
 * Se añade con addLast — precedencia MÍNIMA: cualquier application*.yml del micro
 * (p. ej. los ON de su perfil local) los sobreescribe.
 */
public class ArquiObservabilityDefaults implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> defaults = Map.of(
                "management.otlp.metrics.export.enabled", "false",
                "management.tracing.export.enabled", "false",
                "management.logging.export.otlp.enabled", "false");
        environment.getPropertySources().addLast(
                new MapPropertySource("arqui-observability-defaults", defaults));
    }
}

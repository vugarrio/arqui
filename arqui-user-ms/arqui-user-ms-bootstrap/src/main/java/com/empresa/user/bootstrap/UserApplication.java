package com.empresa.user.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

// Excluimos UserDetailsServiceAutoConfiguration porque usamos autenticación JWT propia.
// Sin esta exclusión, Spring Security generaría una contraseña aleatoria en consola.
@SpringBootApplication(
        scanBasePackages = "com.empresa.user",
        exclude = { UserDetailsServiceAutoConfiguration.class }
)
@EnableJpaRepositories(basePackages = "com.empresa.user.infrastructure.persistence.repository")
@EntityScan(basePackages = "com.empresa.user.infrastructure.persistence.entity")
public class UserApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}

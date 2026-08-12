package es.ugarrio.arqui.product.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Único JAR ejecutable del micro. scanBasePackages sube a la raíz es.ugarrio.arqui.product
 * para ensamblar los adapters de infrastructure (rest, persistence, messaging);
 * los use cases de application NO se escanean: los declara BeanConfiguration.
 * @EnableScheduling activa el relay de la outbox (@Scheduled en infrastructure).
 */
@SpringBootApplication(scanBasePackages = "es.ugarrio.arqui.product")
@EnableScheduling
public class ProductMsApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProductMsApplication.class, args);
    }
}

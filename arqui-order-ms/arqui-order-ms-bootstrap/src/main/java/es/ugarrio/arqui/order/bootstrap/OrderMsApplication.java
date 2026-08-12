package es.ugarrio.arqui.order.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Único JAR ejecutable del micro (:8084). scanBasePackages sube a la raíz es.ugarrio.arqui.order
 * para ensamblar los adapters de infrastructure (rest, persistence, cart, messaging,
 * scheduling, payment); los use cases de application NO se escanean: los declara
 * {@code BeanConfiguration} con su frontera transaccional.
 *
 * @EnableScheduling activa el relay de la outbox y el poller de expiración; @EnableAsync
 * el callback asíncrono del banco mock (como haría un PSP real).
 */
@SpringBootApplication(scanBasePackages = "es.ugarrio.arqui.order")
@EnableScheduling
@EnableAsync
public class OrderMsApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderMsApplication.class, args);
    }
}

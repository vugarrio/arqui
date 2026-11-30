package es.ugarrio.arqui.billing.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * billing-ms (:8086) — facturación de la tienda (fase 4, segundo incremento).
 * Emite la factura simplificada inmutable al consumir OrderPaid de arqui.order.events;
 * después solo se consulta (web: dueño; CMS: gestor) y se descarga en PDF bajo demanda.
 * Diseño: arqui-billing-ms/docs/{analysis,design}.md.
 *
 * scanBasePackages: el código vive en es.ugarrio.arqui.billing.* repartido por módulos Maven
 * (infrastructure-*), no bajo el paquete de esta clase.
 */
@SpringBootApplication(scanBasePackages = "es.ugarrio.arqui.billing")
public class BillingMsApplication {

    public static void main(String[] args) {
        SpringApplication.run(BillingMsApplication.class, args);
    }
}

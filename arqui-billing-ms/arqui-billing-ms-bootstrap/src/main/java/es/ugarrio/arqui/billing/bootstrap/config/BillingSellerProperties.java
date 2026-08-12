package es.ugarrio.arqui.billing.bootstrap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Datos del emisor por configuración (F4B-A5, design.md D-6). Se congelan como
 * SellerSnapshot en cada factura al emitir: cambiar esto NO cambia las ya emitidas (I-3).
 */
@ConfigurationProperties(prefix = "billing.seller")
public record BillingSellerProperties(String legalName, String taxId, String address) {
}

package es.ugarrio.arqui.order.application.checkout.command;

import java.util.UUID;

/**
 * Comando de checkout (UC-05): autosuficiente — la dirección viaja DENTRO (composición en
 * el front, análisis §1) y la clave de idempotencia la genera el cliente (I-14, header
 * Idempotency-Key). shippingAddress null solo si el carrito es 100 % digital (I-9).
 */
public record CheckoutCommand(UUID userId, String idempotencyKey, ShippingAddressData shippingAddress) {

    public record ShippingAddressData(String recipient, String street, String line2,
                                      String postalCode, String city, String province,
                                      String countryCode, String phone) {
    }
}

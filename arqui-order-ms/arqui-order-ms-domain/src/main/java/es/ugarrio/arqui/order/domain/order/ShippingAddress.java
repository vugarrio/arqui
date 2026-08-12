package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

/**
 * Snapshot inmutable de la dirección de envío (análisis §1): llega en el comando de
 * checkout (composición en el front) y se copia tal cual — si el cliente edita su
 * dirección mañana, el pedido de hoy no cambia. Validación sintáctica solamente:
 * order-ms no es dueño de direcciones. line2 es la única opcional.
 */
public record ShippingAddress(String recipient, String street, String line2, String postalCode,
                              String city, String province, String countryCode, String phone) {

    public ShippingAddress {
        requireText(recipient, "El destinatario es obligatorio");
        requireText(street, "La calle es obligatoria");
        requireText(postalCode, "El código postal es obligatorio");
        requireText(city, "La localidad es obligatoria");
        requireText(province, "La provincia es obligatoria");
        requireText(phone, "El teléfono de contacto es obligatorio");
        if (countryCode == null || !countryCode.matches("[A-Z]{2}")) {
            throw new InvalidOrderDataException("Código de país inválido (ISO 3166-1 alfa-2): " + countryCode);
        }
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new InvalidOrderDataException(message);
        }
    }
}

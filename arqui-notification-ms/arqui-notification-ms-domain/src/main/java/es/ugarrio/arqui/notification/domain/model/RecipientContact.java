package es.ugarrio.arqui.notification.domain.model;

/**
 * Value Object que representa el contacto del destinatario.
 * El significado del valor depende del canal:
 * - EMAIL: direccion de correo electronico
 * - SMS: numero de telefono en formato E.164
 * - WEB: userId del usuario conectado via SSE
 */
public record RecipientContact(String value) {

    public RecipientContact {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("RecipientContact no puede estar vacio");
        }
        if (value.length() > 320) {
            throw new IllegalArgumentException("RecipientContact excede 320 caracteres");
        }
    }

    public static RecipientContact of(String value) {
        return new RecipientContact(value);
    }

    @Override
    public String toString() {
        return value;
    }
}

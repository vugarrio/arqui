package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;

import java.util.regex.Pattern;

/**
 * Identidad comercial del producto (I-2): única en el catálogo e inmutable tras el alta.
 * Formato: mayúsculas/dígitos/guiones, 3-40 caracteres, empieza por alfanumérico.
 */
public record Sku(String value) {

    private static final Pattern FORMAT = Pattern.compile("[A-Z0-9][A-Z0-9-]{2,39}");

    public Sku {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidProductDataException(
                    "SKU inválido: '" + value + "' (formato esperado: mayúsculas, dígitos y guiones, 3-40 caracteres)");
        }
    }

    public static Sku of(String value) {
        return new Sku(value);
    }
}

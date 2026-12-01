package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;

/**
 * Referencias LÓGICAS al masterdata del servicio de masterdata (fase futura) — solo ids,
 * nunca el dato expandido. Ids opacos como String: ese servicio aún no existe y su tipo de
 * id tampoco; no apostamos.
 */
public record MasterdataRefs(String categoryId, String brandId, String taxRateId) {

    public MasterdataRefs {
        requireNonBlank(categoryId, "categoría");
        requireNonBlank(brandId, "marca");
        requireNonBlank(taxRateId, "tipo de IVA");
    }

    private static void requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidProductDataException("La referencia de " + field + " es obligatoria");
        }
    }
}

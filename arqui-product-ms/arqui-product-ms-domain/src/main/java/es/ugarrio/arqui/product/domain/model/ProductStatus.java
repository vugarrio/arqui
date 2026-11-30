package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;

import java.time.Instant;

/**
 * Ciclo de vida comercial (I-3): BORRADOR → PUBLICADO → DESCATALOGADO (terminal).
 * Sealed porque los estados llevan datos distintos y las transiciones se resuelven con
 * switch exhaustivo: añadir SUSPENDIDO en fase 2-3 romperá la compilación de cada
 * transición — que es exactamente el aviso que queremos.
 */
public sealed interface ProductStatus {

    record Draft() implements ProductStatus {
    }

    record Published(Instant publishedAt) implements ProductStatus {
        public Published {
            if (publishedAt == null) {
                throw new InvalidProductDataException("La fecha de publicación es obligatoria");
            }
        }
    }

    /** reason es opcional (UC-05); discontinuedAt no. */
    record Discontinued(Instant discontinuedAt, String reason) implements ProductStatus {
        public Discontinued {
            if (discontinuedAt == null) {
                throw new InvalidProductDataException("La fecha de descatalogación es obligatoria");
            }
        }
    }
}

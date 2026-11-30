package es.ugarrio.arqui.product.application.product.result;

import es.ugarrio.arqui.product.domain.model.Product;

import java.util.List;

/**
 * Resultado de UC-01/UC-02 en borrador: el producto y los avisos de masterdata
 * desconocida (I-6 blanda — se admite con aviso, la réplica puede ir por detrás).
 */
public record ProductWithWarnings(Product product, List<String> masterdataWarnings) {

    public ProductWithWarnings {
        masterdataWarnings = List.copyOf(masterdataWarnings);
    }
}

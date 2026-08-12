package es.ugarrio.arqui.product.domain.exception;

/** I-2: el SKU es único en todo el catálogo (y queda reservado tras descatalogar, A-6). */
public final class DuplicateSkuException extends ProductException {

    public DuplicateSkuException(String sku) {
        super("Ya existe un producto con SKU " + sku);
    }
}

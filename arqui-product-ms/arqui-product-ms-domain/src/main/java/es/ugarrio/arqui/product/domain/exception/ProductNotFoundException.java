package es.ugarrio.arqui.product.domain.exception;

/**
 * Producto inexistente — o invisible para quien pregunta: la consulta pública responde
 * "no existe" también ante borradores y descatalogados (no revela su existencia).
 */
public final class ProductNotFoundException extends ProductException {

    public ProductNotFoundException(String identifier) {
        super("No existe el producto " + identifier);
    }
}

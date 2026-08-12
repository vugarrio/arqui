package es.ugarrio.arqui.order.domain.shared;

/**
 * Tipo de producto replicado desde product-ms. Enum plano: no lleva datos y no cambia
 * por fase — sealed aquí sería ceremonia.
 */
public enum ProductType {
    PHYSICAL,
    DIGITAL
}

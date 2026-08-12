package es.ugarrio.arqui.product.domain.model;

/**
 * Naturaleza comercial, inmutable tras el alta (I-5: cambiarla = producto nuevo).
 * Enum y no sealed: es plano, sin datos por variante — sealed aquí sería ceremonia.
 */
public enum ProductType {
    PHYSICAL,
    DIGITAL
}

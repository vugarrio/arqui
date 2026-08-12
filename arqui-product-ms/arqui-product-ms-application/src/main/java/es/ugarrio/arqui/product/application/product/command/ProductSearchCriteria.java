package es.ugarrio.arqui.product.application.product.command;

/**
 * UC-06 (listado CMS): filtros básicos, todos opcionales salvo la paginación.
 * StatusFilter es un concepto de CONSULTA, deliberadamente separado del sealed
 * ProductStatus (que es máquina de estados con datos, no un filtro).
 */
public record ProductSearchCriteria(
        String text,
        String categoryId,
        StatusFilter status,
        int page,
        int size) {

    public enum StatusFilter {
        DRAFT,
        PUBLISHED,
        DISCONTINUED
    }
}

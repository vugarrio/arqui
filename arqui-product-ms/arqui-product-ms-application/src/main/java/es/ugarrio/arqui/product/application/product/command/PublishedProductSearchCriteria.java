package es.ugarrio.arqui.product.application.product.command;

/** UC-07 (listado web público): sin filtro de estado — solo PUBLICADO por construcción. */
public record PublishedProductSearchCriteria(
        String text,
        String categoryId,
        int page,
        int size) {
}

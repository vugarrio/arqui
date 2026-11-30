package es.ugarrio.arqui.product.application.common;

import java.util.List;

/** Página de resultados agnóstica de framework: nada de {@code org.springframework.data} aquí. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {

    public int totalPages() {
        return size == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
    }
}

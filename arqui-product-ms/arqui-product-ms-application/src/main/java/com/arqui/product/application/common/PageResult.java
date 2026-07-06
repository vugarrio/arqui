package com.arqui.product.application.common;

import java.util.List;

/** Página de resultados agnóstica de framework (patrón user-ms: nada de Spring Data aquí). */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {

    public int totalPages() {
        return size == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
    }
}

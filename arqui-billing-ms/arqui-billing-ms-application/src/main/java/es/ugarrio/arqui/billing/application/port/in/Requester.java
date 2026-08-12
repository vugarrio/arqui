package es.ugarrio.arqui.billing.application.port.in;

import java.util.UUID;

/**
 * Quién pregunta, extraído del JWT por el controller: {@code userId} = claim sub;
 * {@code manager} = ROLE_ADMIN. Las queries aplican la visibilidad (design.md §6):
 * el gestor ve todo; el dueño solo lo suyo — y lo ajeno responde como inexistente
 * (404, no se filtra existencia).
 */
public record Requester(UUID userId, boolean manager) {

    public boolean canSee(UUID invoiceUserId) {
        return manager || userId.equals(invoiceUserId);
    }
}

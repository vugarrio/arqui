package es.ugarrio.arqui.product.domain.event;

import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.time.Instant;

/**
 * Eventos de dominio que salen al bus (Published Language). El envelope técnico
 * (eventId, schemaVersion…) NO vive aquí: lo añade el adapter de outbox al serializar.
 * Sealed: el relay de outbox y los contract tests hacen switch exhaustivo por tipo.
 *
 * Decisión de contrato: el evento de primera publicación se llama ProductPublished
 * (no ProductCreated) — se emite al publicar, no al alta del borrador; el nombre no miente.
 */
public sealed interface ProductEvent
        permits ProductPublished, ProductUpdated, PriceChanged, ProductDiscontinued {

    ProductId productId();

    Sku sku();

    Instant occurredOn();
}

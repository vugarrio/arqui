package es.ugarrio.arqui.product.infrastructure.persistence.mapper;

import es.ugarrio.arqui.product.domain.model.DigitalAssetRef;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.PricePeriod;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.ProductStatus;
import es.ugarrio.arqui.product.domain.model.ProductType;
import es.ugarrio.arqui.product.domain.model.Sku;
import es.ugarrio.arqui.product.infrastructure.persistence.entity.PricePeriodEntity;
import es.ugarrio.arqui.product.infrastructure.persistence.entity.ProductEntity;

import java.time.Instant;

/**
 * Mapper explícito entity ↔ domain. La reconstitución usa la factoría
 * {@link Product#reconstitute}: no re-valida negocio ni emite eventos.
 *
 * Los tokens de tipo/estado en BD son los del dominio (PHYSICAL/DIGITAL,
 * DRAFT/PUBLISHED/DISCONTINUED): una tabla de traducción a castellano solo
 * añadiría un punto de fallo sin valor (decisión de implementación).
 */
public final class ProductPersistenceMapper {

    private ProductPersistenceMapper() {
    }

    public static ProductEntity toEntity(Product product, Instant updatedAt) {
        record Lifecycle(String status, Instant publishedAt, Instant discontinuedAt, String reason) {
        }
        var lifecycle = switch (product.status()) {
            case ProductStatus.Draft _ -> new Lifecycle("DRAFT", null, null, null);
            case ProductStatus.Published published ->
                    new Lifecycle("PUBLISHED", published.publishedAt(), null, null);
            case ProductStatus.Discontinued discontinued ->
                    new Lifecycle("DISCONTINUED", null, discontinued.discontinuedAt(), discontinued.reason());
        };

        var history = product.priceHistory().stream()
                .map(ProductPersistenceMapper::toEntity)
                .toList();

        return new ProductEntity(
                product.id().value(),
                product.sku().value(),
                product.name(),
                product.description(),
                product.type().name(),
                lifecycle.status(),
                product.masterdataRefs().categoryId(),
                product.masterdataRefs().brandId(),
                product.masterdataRefs().taxRateId(),
                product.mainImageUrl(),
                product.digitalAssetRef() == null ? null : product.digitalAssetRef().value(),
                product.currentPrice().amount(),
                product.currentPrice().currency(),
                lifecycle.publishedAt(),
                lifecycle.discontinuedAt(),
                lifecycle.reason(),
                product.version(),
                updatedAt,
                history);
    }

    public static Product toDomain(ProductEntity entity) {
        var status = switch (entity.status()) {
            case "DRAFT" -> new ProductStatus.Draft();
            case "PUBLISHED" -> (ProductStatus) new ProductStatus.Published(entity.publishedAt());
            case "DISCONTINUED" ->
                    new ProductStatus.Discontinued(entity.discontinuedAt(), entity.discontinuedReason());
            default -> throw new IllegalStateException("Estado de producto desconocido en BD: " + entity.status());
        };

        var history = entity.priceHistory().stream()
                .map(ProductPersistenceMapper::toDomain)
                .toList();

        return Product.reconstitute(
                new ProductId(entity.id()),
                new Sku(entity.sku()),
                entity.name(),
                entity.description(),
                ProductType.valueOf(entity.type()),
                status,
                new MasterdataRefs(entity.categoryId(), entity.brandId(), entity.taxRateId()),
                entity.mainImageUrl(),
                entity.digitalAssetRef() == null ? null : new DigitalAssetRef(entity.digitalAssetRef()),
                Money.of(entity.currentPriceAmount(), entity.currentPriceCurrency()),
                history,
                entity.version());
    }

    // ------------------------------------------------------------------ privados

    private static PricePeriodEntity toEntity(PricePeriod period) {
        return new PricePeriodEntity(
                period.price().amount(),
                period.price().currency(),
                period.validFrom(),
                period.validTo(),
                period.reason(),
                period.changedBy());
    }

    private static PricePeriod toDomain(PricePeriodEntity entity) {
        return new PricePeriod(
                Money.of(entity.amount(), entity.currency()),
                entity.validFrom(),
                entity.validTo(),
                entity.reason(),
                entity.changedBy());
    }
}

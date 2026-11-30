package es.ugarrio.arqui.product.infrastructure.rest.mapper;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.product.command.ChangePriceCommand;
import es.ugarrio.arqui.product.application.product.command.CreateProductCommand;
import es.ugarrio.arqui.product.application.product.command.DiscontinueProductCommand;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.application.product.command.UpdateProductCommand;
import es.ugarrio.arqui.product.application.product.result.ProductWithWarnings;
import es.ugarrio.arqui.product.domain.model.PricePeriod;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.ProductStatus;
import es.ugarrio.arqui.product.infrastructure.rest.model.ChangePriceRequest;
import es.ugarrio.arqui.product.infrastructure.rest.model.CreateProductRequest;
import es.ugarrio.arqui.product.infrastructure.rest.model.MoneyDto;
import es.ugarrio.arqui.product.infrastructure.rest.model.PricePeriodResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductPageResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductWithWarningsResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.PublishedProductPageResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.PublishedProductResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.UpdateProductRequest;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Mapper explícito DTO generado ↔ command/domain (a mano, sin MapStruct: el volumen no lo
 * justifica y el código explícito es navegable). Los VOs no se construyen aquí: los commands
 * llevan primitivos y la validación de invariantes es del dominio, no del transporte.
 */
public final class ProductRestMapper {

    private ProductRestMapper() {
    }

    // ------------------------------------------------------------- request → command

    public static CreateProductCommand toCreateCommand(CreateProductRequest request, String actorId) {
        return new CreateProductCommand(
                request.getSku(),
                request.getName(),
                es.ugarrio.arqui.product.domain.model.ProductType.valueOf(request.getType().getValue()),
                request.getDescription(),
                request.getCategoryId(),
                request.getBrandId(),
                request.getTaxRateId(),
                request.getMainImageUrl(),
                request.getDigitalAssetRef(),
                request.getInitialPriceAmount(),
                request.getInitialPriceCurrency(),
                actorId);
    }

    public static UpdateProductCommand toUpdateCommand(UUID id, UpdateProductRequest request) {
        return new UpdateProductCommand(
                new ProductId(id),
                request.getName(),
                request.getDescription(),
                request.getMainImageUrl(),
                request.getCategoryId(),
                request.getBrandId(),
                request.getTaxRateId(),
                request.getDigitalAssetRef());
    }

    public static ChangePriceCommand toChangePriceCommand(UUID id, ChangePriceRequest request, String actorId) {
        return new ChangePriceCommand(
                new ProductId(id),
                request.getAmount(),
                request.getCurrency(),
                request.getReason(),
                actorId);
    }

    public static DiscontinueProductCommand toDiscontinueCommand(UUID id, String reason) {
        return new DiscontinueProductCommand(new ProductId(id), reason);
    }

    public static ProductSearchCriteria.StatusFilter toStatusFilter(
            es.ugarrio.arqui.product.infrastructure.rest.model.ProductStatus status) {
        return status == null ? null : ProductSearchCriteria.StatusFilter.valueOf(status.getValue());
    }

    // ------------------------------------------------------------- domain → response

    public static ProductResponse toResponse(Product product) {
        var response = new ProductResponse()
                .id(product.id().value())
                .sku(product.sku().value())
                .name(product.name())
                .description(product.description())
                .type(es.ugarrio.arqui.product.infrastructure.rest.model.ProductType.fromValue(product.type().name()))
                .categoryId(product.masterdataRefs().categoryId())
                .brandId(product.masterdataRefs().brandId())
                .taxRateId(product.masterdataRefs().taxRateId())
                .mainImageUrl(product.mainImageUrl())
                .digitalAssetRef(product.digitalAssetRef() == null ? null : product.digitalAssetRef().value())
                .currentPrice(toMoneyDto(product));

        // Ciclo de vida aplanado: switch exhaustivo sobre el sealed ProductStatus
        switch (product.status()) {
            case ProductStatus.Draft _ ->
                    response.status(es.ugarrio.arqui.product.infrastructure.rest.model.ProductStatus.DRAFT);
            case ProductStatus.Published published -> response
                    .status(es.ugarrio.arqui.product.infrastructure.rest.model.ProductStatus.PUBLISHED)
                    .publishedAt(toOffset(published.publishedAt()));
            case ProductStatus.Discontinued discontinued -> response
                    .status(es.ugarrio.arqui.product.infrastructure.rest.model.ProductStatus.DISCONTINUED)
                    .discontinuedAt(toOffset(discontinued.discontinuedAt()))
                    .discontinuedReason(discontinued.reason());
        }
        return response;
    }

    public static ProductWithWarningsResponse toResponse(ProductWithWarnings result) {
        return new ProductWithWarningsResponse()
                .product(toResponse(result.product()))
                .masterdataWarnings(result.masterdataWarnings());
    }

    /** Ficha pública: sin maquinaria de ciclo de vida (siempre PUBLISHED) ni digitalAssetRef. */
    public static PublishedProductResponse toPublishedResponse(Product product) {
        var publishedAt = product.status() instanceof ProductStatus.Published published
                ? toOffset(published.publishedAt())
                : null; // por construcción no ocurre: el port in público solo devuelve PUBLICADO
        return new PublishedProductResponse()
                .id(product.id().value())
                .sku(product.sku().value())
                .name(product.name())
                .description(product.description())
                .type(es.ugarrio.arqui.product.infrastructure.rest.model.ProductType.fromValue(product.type().name()))
                .categoryId(product.masterdataRefs().categoryId())
                .brandId(product.masterdataRefs().brandId())
                .taxRateId(product.masterdataRefs().taxRateId())
                .mainImageUrl(product.mainImageUrl())
                .currentPrice(toMoneyDto(product))
                .publishedAt(publishedAt);
    }

    /** Historial de precios, de la vigencia más reciente a la más antigua (contrato). */
    public static List<PricePeriodResponse> toPriceHistoryResponse(Product product) {
        return product.priceHistory().reversed().stream()
                .map(ProductRestMapper::toPricePeriodResponse)
                .toList();
    }

    public static ProductPageResponse toPageResponse(PageResult<Product> page) {
        return new ProductPageResponse()
                .content(page.content().stream().map(ProductRestMapper::toResponse).toList())
                .page(page.page())
                .size(page.size())
                .totalElements(page.totalElements())
                .totalPages(page.totalPages());
    }

    public static PublishedProductPageResponse toPublishedPageResponse(PageResult<Product> page) {
        return new PublishedProductPageResponse()
                .content(page.content().stream().map(ProductRestMapper::toPublishedResponse).toList())
                .page(page.page())
                .size(page.size())
                .totalElements(page.totalElements())
                .totalPages(page.totalPages());
    }

    // ------------------------------------------------------------------ privados

    private static PricePeriodResponse toPricePeriodResponse(PricePeriod period) {
        return new PricePeriodResponse()
                .price(new MoneyDto().amount(period.price().amount()).currency(period.price().currency()))
                .validFrom(toOffset(period.validFrom()))
                .validTo(period.validTo() == null ? null : toOffset(period.validTo()))
                .reason(period.reason())
                .changedBy(period.changedBy());
    }

    private static MoneyDto toMoneyDto(Product product) {
        return new MoneyDto()
                .amount(product.currentPrice().amount())
                .currency(product.currentPrice().currency());
    }

    private static OffsetDateTime toOffset(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}

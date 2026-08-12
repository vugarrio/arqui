package es.ugarrio.arqui.product.infrastructure.rest.controller;

import es.ugarrio.arqui.platform.security.CurrentUser;
import es.ugarrio.arqui.product.application.port.in.product.ChangePriceUseCase;
import es.ugarrio.arqui.product.application.port.in.product.CreateProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.DiscontinueProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.GetProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.PublishProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.SearchProductsUseCase;
import es.ugarrio.arqui.product.application.port.in.product.UpdateProductUseCase;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.infrastructure.rest.api.ProductsApi;
import es.ugarrio.arqui.product.infrastructure.rest.mapper.ProductRestMapper;
import es.ugarrio.arqui.product.infrastructure.rest.model.ChangePriceRequest;
import es.ugarrio.arqui.product.infrastructure.rest.model.CreateProductRequest;
import es.ugarrio.arqui.product.infrastructure.rest.model.DiscontinueProductRequest;
import es.ugarrio.arqui.product.infrastructure.rest.model.PricePeriodResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductPageResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductStatus;
import es.ugarrio.arqui.product.infrastructure.rest.model.ProductWithWarningsResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.UpdateProductRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * Superficie CMS (rol admin). Implementa la interfaz generada desde openapi.yaml
 * (API-first: lo generado no se edita) e invoca los ports in directamente —
 * sin mediator ni bus de comandos (decisión PO 2026-07-06).
 */
@RestController
public class ProductController implements ProductsApi {

    private final CreateProductUseCase createProductUseCase;
    private final UpdateProductUseCase updateProductUseCase;
    private final PublishProductUseCase publishProductUseCase;
    private final ChangePriceUseCase changePriceUseCase;
    private final DiscontinueProductUseCase discontinueProductUseCase;
    private final GetProductUseCase getProductUseCase;
    private final SearchProductsUseCase searchProductsUseCase;

    public ProductController(CreateProductUseCase createProductUseCase,
                             UpdateProductUseCase updateProductUseCase,
                             PublishProductUseCase publishProductUseCase,
                             ChangePriceUseCase changePriceUseCase,
                             DiscontinueProductUseCase discontinueProductUseCase,
                             GetProductUseCase getProductUseCase,
                             SearchProductsUseCase searchProductsUseCase) {
        this.createProductUseCase = createProductUseCase;
        this.updateProductUseCase = updateProductUseCase;
        this.publishProductUseCase = publishProductUseCase;
        this.changePriceUseCase = changePriceUseCase;
        this.discontinueProductUseCase = discontinueProductUseCase;
        this.getProductUseCase = getProductUseCase;
        this.searchProductsUseCase = searchProductsUseCase;
    }

    @Override
    public ResponseEntity<ProductWithWarningsResponse> createProduct(CreateProductRequest createProductRequest) {
        // Fase 6: el actor de auditoria es el sub del JWT validado (la cabecera
        // x-user-id del gateway queda como traza y aqui se ignora)
        var actorId = CurrentUser.fromContext().userId().toString();
        var result = createProductUseCase.execute(ProductRestMapper.toCreateCommand(createProductRequest, actorId));
        var location = URI.create("/api/products/" + result.product().id().value());
        return ResponseEntity.created(location).body(ProductRestMapper.toResponse(result));
    }

    @Override
    public ResponseEntity<ProductWithWarningsResponse> updateProduct(UUID id,
                                                                     UpdateProductRequest updateProductRequest) {
        var result = updateProductUseCase.execute(ProductRestMapper.toUpdateCommand(id, updateProductRequest));
        return ResponseEntity.ok(ProductRestMapper.toResponse(result));
    }

    @Override
    public ResponseEntity<ProductResponse> publishProduct(UUID id) {
        var product = publishProductUseCase.execute(new ProductId(id));
        return ResponseEntity.ok(ProductRestMapper.toResponse(product));
    }

    @Override
    public ResponseEntity<ProductResponse> changePrice(UUID id, ChangePriceRequest changePriceRequest) {
        var actorId = CurrentUser.fromContext().userId().toString();
        var product = changePriceUseCase.execute(
                ProductRestMapper.toChangePriceCommand(id, changePriceRequest, actorId));
        return ResponseEntity.status(201).body(ProductRestMapper.toResponse(product));
    }

    @Override
    public ResponseEntity<List<PricePeriodResponse>> getPriceHistory(UUID id) {
        // Se sirve desde GetProductUseCase: el historial vive dentro del agregado (no hay port dedicado)
        var product = getProductUseCase.execute(new ProductId(id));
        return ResponseEntity.ok(ProductRestMapper.toPriceHistoryResponse(product));
    }

    @Override
    public ResponseEntity<ProductResponse> discontinueProduct(UUID id,
                                                              DiscontinueProductRequest discontinueProductRequest) {
        var reason = discontinueProductRequest == null ? null : discontinueProductRequest.getReason();
        var product = discontinueProductUseCase.execute(ProductRestMapper.toDiscontinueCommand(id, reason));
        return ResponseEntity.ok(ProductRestMapper.toResponse(product));
    }

    @Override
    public ResponseEntity<ProductPageResponse> searchProducts(ProductStatus status, String categoryId,
                                                              String text, Integer page, Integer size) {
        var criteria = new ProductSearchCriteria(
                normalize(text),
                normalize(categoryId),
                ProductRestMapper.toStatusFilter(status),
                page,
                size);
        return ResponseEntity.ok(ProductRestMapper.toPageResponse(searchProductsUseCase.execute(criteria)));
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

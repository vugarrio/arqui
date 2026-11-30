package es.ugarrio.arqui.product.infrastructure.rest.controller;

import es.ugarrio.arqui.product.application.port.in.product.GetPublishedProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.SearchPublishedProductsUseCase;
import es.ugarrio.arqui.product.application.product.command.PublishedProductSearchCriteria;
import es.ugarrio.arqui.product.infrastructure.rest.api.PublishedProductsApi;
import es.ugarrio.arqui.product.infrastructure.rest.mapper.ProductRestMapper;
import es.ugarrio.arqui.product.infrastructure.rest.model.PublishedProductPageResponse;
import es.ugarrio.arqui.product.infrastructure.rest.model.PublishedProductResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Superficie web pública (sin autenticación). Solo ve PUBLICADO por construcción:
 * los ports in públicos no saben listar borradores — la protección no es un if aquí.
 */
@RestController
public class PublishedProductController implements PublishedProductsApi {

    private final GetPublishedProductUseCase getPublishedProductUseCase;
    private final SearchPublishedProductsUseCase searchPublishedProductsUseCase;

    public PublishedProductController(GetPublishedProductUseCase getPublishedProductUseCase,
                                      SearchPublishedProductsUseCase searchPublishedProductsUseCase) {
        this.getPublishedProductUseCase = getPublishedProductUseCase;
        this.searchPublishedProductsUseCase = searchPublishedProductsUseCase;
    }

    @Override
    public ResponseEntity<PublishedProductResponse> getPublishedProduct(String idOrSku) {
        var product = getPublishedProductUseCase.execute(idOrSku);
        return ResponseEntity.ok(ProductRestMapper.toPublishedResponse(product));
    }

    @Override
    public ResponseEntity<PublishedProductPageResponse> searchPublishedProducts(String categoryId,
                                                                                Integer page, Integer size) {
        // El listado público no expone búsqueda por texto en fase 1: text = null
        var criteria = new PublishedProductSearchCriteria(
                null,
                categoryId == null || categoryId.isBlank() ? null : categoryId.trim(),
                page,
                size);
        return ResponseEntity.ok(
                ProductRestMapper.toPublishedPageResponse(searchPublishedProductsUseCase.execute(criteria)));
    }
}

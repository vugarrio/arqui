package com.arqui.product.application.product.usecase;

import com.arqui.product.application.port.in.product.GetPublishedProductUseCase;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.domain.exception.InvalidProductDataException;
import com.arqui.product.domain.exception.ProductNotFoundException;
import com.arqui.product.domain.model.Product;
import com.arqui.product.domain.model.ProductId;
import com.arqui.product.domain.model.ProductStatus;
import com.arqui.product.domain.model.Sku;

import java.util.Optional;

// Sin @Service/@Transactional: bean en bootstrap (patron user-ms).
public class GetPublishedProductUseCaseImpl implements GetPublishedProductUseCase {

    private final ProductRepository productRepository;

    public GetPublishedProductUseCaseImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public Product execute(String idOrSku) {
        return findByIdOrSku(idOrSku)
                // No publicado => "no existe" para el publico: no se revela el estado editorial
                .filter(product -> product.status() instanceof ProductStatus.Published)
                .orElseThrow(() -> new ProductNotFoundException(idOrSku));
    }

    private Optional<Product> findByIdOrSku(String raw) {
        try {
            return productRepository.findById(ProductId.of(raw));
        } catch (InvalidProductDataException notAnId) {
            try {
                return productRepository.findBySku(Sku.of(raw));
            } catch (InvalidProductDataException notASkuEither) {
                return Optional.empty(); // entrada rara => 404, no 400: endpoint publico
            }
        }
    }
}

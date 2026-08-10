package com.arqui.product.application.product.usecase;

import com.arqui.product.application.port.in.product.GetProductUseCase;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.domain.exception.ProductNotFoundException;
import com.arqui.product.domain.model.Product;
import com.arqui.product.domain.model.ProductId;

// Sin @Service/@Transactional: bean en bootstrap (patron user-ms).
public class GetProductUseCaseImpl implements GetProductUseCase {

    private final ProductRepository productRepository;

    public GetProductUseCaseImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public Product execute(ProductId productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId.value().toString()));
    }
}

package com.arqui.product.application.product.usecase;

import com.arqui.product.application.common.PageResult;
import com.arqui.product.application.port.in.product.SearchProductsUseCase;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.ProductSearchCriteria;
import com.arqui.product.domain.model.Product;

// Sin @Service/@Transactional: bean en boot (patron user-ms).
public class SearchProductsUseCaseImpl implements SearchProductsUseCase {

    private final ProductRepository productRepository;

    public SearchProductsUseCaseImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public PageResult<Product> execute(ProductSearchCriteria criteria) {
        return productRepository.search(criteria);
    }
}

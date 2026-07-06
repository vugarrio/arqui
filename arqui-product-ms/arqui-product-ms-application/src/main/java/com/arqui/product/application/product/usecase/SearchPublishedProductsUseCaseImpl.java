package com.arqui.product.application.product.usecase;

import com.arqui.product.application.common.PageResult;
import com.arqui.product.application.port.in.product.SearchPublishedProductsUseCase;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.ProductSearchCriteria;
import com.arqui.product.application.product.command.PublishedProductSearchCriteria;
import com.arqui.product.domain.model.Product;

// Sin @Service/@Transactional: bean en boot (patron user-ms).
public class SearchPublishedProductsUseCaseImpl implements SearchPublishedProductsUseCase {

    private final ProductRepository productRepository;

    public SearchPublishedProductsUseCaseImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public PageResult<Product> execute(PublishedProductSearchCriteria criteria) {
        // El estado se fija AQUI, no llega del cliente: solo PUBLICADO por construccion.
        var cmsCriteria = new ProductSearchCriteria(
                criteria.text(),
                criteria.categoryId(),
                ProductSearchCriteria.StatusFilter.PUBLISHED,
                criteria.page(),
                criteria.size());
        return productRepository.search(cmsCriteria);
    }
}

package com.arqui.product.application.product.usecase;

import com.arqui.product.application.common.PageResult;
import com.arqui.product.application.port.in.product.SearchPublishedProductsUseCase;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.ProductSearchCriteria;
import com.arqui.product.application.product.command.PublishedProductSearchCriteria;
import com.arqui.product.domain.model.Product;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Sin @Service/@Transactional: bean en bootstrap (patron user-ms).
public class SearchPublishedProductsUseCaseImpl implements SearchPublishedProductsUseCase {

    private static final Logger log = LoggerFactory.getLogger(SearchPublishedProductsUseCaseImpl.class);

    private final ProductRepository productRepository;

    public SearchPublishedProductsUseCaseImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public PageResult<Product> execute(PublishedProductSearchCriteria criteria) {
        log.debug("[SearchPublishedProducts] IN  text={} categoryId={} page={} size={}",
                criteria.text(), criteria.categoryId(), criteria.page(), criteria.size());

        // El estado se fija AQUI, no llega del cliente: solo PUBLICADO por construccion.
        var cmsCriteria = new ProductSearchCriteria(
                criteria.text(),
                criteria.categoryId(),
                ProductSearchCriteria.StatusFilter.PUBLISHED,
                criteria.page(),
                criteria.size());
        var result = productRepository.search(cmsCriteria);
        log.debug("[SearchPublishedProducts] OUT totalElements={} totalPages={} page={}",
                result.totalElements(), result.totalPages(), result.page());
        return result;
    }
}

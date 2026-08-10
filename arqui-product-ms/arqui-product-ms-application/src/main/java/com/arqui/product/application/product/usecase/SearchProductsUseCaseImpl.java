package com.arqui.product.application.product.usecase;

import com.arqui.product.application.common.PageResult;
import com.arqui.product.application.port.in.product.SearchProductsUseCase;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.ProductSearchCriteria;
import com.arqui.product.domain.model.Product;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Sin @Service/@Transactional: bean en bootstrap (patron user-ms).
public class SearchProductsUseCaseImpl implements SearchProductsUseCase {

    private static final Logger log = LoggerFactory.getLogger(SearchProductsUseCaseImpl.class);

    private final ProductRepository productRepository;

    public SearchProductsUseCaseImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public PageResult<Product> execute(ProductSearchCriteria criteria) {
        log.debug("[SearchProducts] IN  text={} categoryId={} status={} page={} size={}",
                criteria.text(), criteria.categoryId(), criteria.status(), criteria.page(), criteria.size());
        var result = productRepository.search(criteria);
        log.debug("[SearchProducts] OUT totalElements={} totalPages={} page={}",
                result.totalElements(), result.totalPages(), result.page());
        return result;
    }
}

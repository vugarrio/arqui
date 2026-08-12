package es.ugarrio.arqui.product.application.product.usecase;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.port.in.product.SearchProductsUseCase;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.Product;

import lombok.extern.slf4j.Slf4j;

// Sin @Service/@Transactional: bean en bootstrap (patron user-ms).
@Slf4j
public class SearchProductsUseCaseImpl implements SearchProductsUseCase {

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

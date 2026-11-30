package es.ugarrio.arqui.product.application.product.usecase;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.port.in.product.SearchPublishedProductsUseCase;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.application.product.command.PublishedProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.Product;

import lombok.extern.slf4j.Slf4j;

// Sin @Service/@Transactional: bean en bootstrap (patron user-ms).
@Slf4j
public class SearchPublishedProductsUseCaseImpl implements SearchPublishedProductsUseCase {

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

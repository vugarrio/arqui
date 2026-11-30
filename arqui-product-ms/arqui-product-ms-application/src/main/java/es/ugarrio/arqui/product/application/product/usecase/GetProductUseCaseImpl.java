package es.ugarrio.arqui.product.application.product.usecase;

import es.ugarrio.arqui.product.application.port.in.product.GetProductUseCase;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.domain.exception.ProductNotFoundException;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;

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

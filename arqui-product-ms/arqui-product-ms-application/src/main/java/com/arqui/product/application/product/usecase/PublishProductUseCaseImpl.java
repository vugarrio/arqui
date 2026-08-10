package com.arqui.product.application.product.usecase;

import com.arqui.product.application.port.in.product.PublishProductUseCase;
import com.arqui.product.application.port.out.messaging.ProductEventPublisher;
import com.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.domain.exception.ProductNotFoundException;
import com.arqui.product.domain.model.Product;
import com.arqui.product.domain.model.ProductId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;

// Sin @Service/@Transactional: bean y frontera transaccional en bootstrap (patron user-ms).
public class PublishProductUseCaseImpl implements PublishProductUseCase {

    private static final Logger log = LoggerFactory.getLogger(PublishProductUseCaseImpl.class);

    private final ProductRepository productRepository;
    private final MasterdataReplicaRepository masterdataReplicaRepository;
    private final ProductEventPublisher productEventPublisher;
    private final Clock clock;

    public PublishProductUseCaseImpl(ProductRepository productRepository,
                                     MasterdataReplicaRepository masterdataReplicaRepository,
                                     ProductEventPublisher productEventPublisher,
                                     Clock clock) {
        this.productRepository = productRepository;
        this.masterdataReplicaRepository = masterdataReplicaRepository;
        this.productEventPublisher = productEventPublisher;
        this.clock = clock;
    }

    @Override
    public Product execute(ProductId productId) {
        log.debug("[PublishProduct] IN  productId={}", productId.value());

        var product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId.value().toString()));

        var verification = masterdataReplicaRepository.verify(product.masterdataRefs()); // I-6 estricta
        product.publish(verification, clock.instant());

        var events = product.pullDomainEvents();
        var saved = productRepository.save(product);
        productEventPublisher.publish(events); // ProductPublished via outbox, misma tx
        log.info("[PublishProduct] Producto {} ({}) publicado", saved.id().value(), saved.sku().value());
        return saved;
    }
}

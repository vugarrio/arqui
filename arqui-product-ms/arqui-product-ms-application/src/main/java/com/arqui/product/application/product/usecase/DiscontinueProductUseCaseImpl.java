package com.arqui.product.application.product.usecase;

import com.arqui.product.application.port.in.product.DiscontinueProductUseCase;
import com.arqui.product.application.port.out.messaging.ProductEventPublisher;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.DiscontinueProductCommand;
import com.arqui.product.domain.exception.ProductNotFoundException;
import com.arqui.product.domain.model.Product;

import lombok.extern.slf4j.Slf4j;

import java.time.Clock;

// Sin @Service/@Transactional: bean y frontera transaccional en bootstrap (patron user-ms).
@Slf4j
public class DiscontinueProductUseCaseImpl implements DiscontinueProductUseCase {

    private final ProductRepository productRepository;
    private final ProductEventPublisher productEventPublisher;
    private final Clock clock;

    public DiscontinueProductUseCaseImpl(ProductRepository productRepository,
                                         ProductEventPublisher productEventPublisher,
                                         Clock clock) {
        this.productRepository = productRepository;
        this.productEventPublisher = productEventPublisher;
        this.clock = clock;
    }

    @Override
    public Product execute(DiscontinueProductCommand command) {
        log.debug("[DiscontinueProduct] IN  productId={} reason={}", command.productId().value(), command.reason());

        var product = productRepository.findById(command.productId())
                .orElseThrow(() -> new ProductNotFoundException(command.productId().value().toString()));

        product.discontinue(command.reason(), clock.instant());

        var events = product.pullDomainEvents();
        var saved = productRepository.save(product);
        productEventPublisher.publish(events);
        log.info("[DiscontinueProduct] Producto {} descatalogado", saved.id().value());
        return saved;
    }
}

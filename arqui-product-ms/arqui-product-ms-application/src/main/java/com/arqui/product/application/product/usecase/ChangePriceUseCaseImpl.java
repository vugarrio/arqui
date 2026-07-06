package com.arqui.product.application.product.usecase;

import com.arqui.product.application.port.in.product.ChangePriceUseCase;
import com.arqui.product.application.port.out.messaging.ProductEventPublisher;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.ChangePriceCommand;
import com.arqui.product.domain.exception.ProductNotFoundException;
import com.arqui.product.domain.model.Money;
import com.arqui.product.domain.model.Product;

import java.time.Clock;

// Sin @Service/@Transactional: bean y frontera transaccional en boot (patron user-ms).
public class ChangePriceUseCaseImpl implements ChangePriceUseCase {

    private final ProductRepository productRepository;
    private final ProductEventPublisher productEventPublisher;
    private final Clock clock;

    public ChangePriceUseCaseImpl(ProductRepository productRepository,
                                  ProductEventPublisher productEventPublisher,
                                  Clock clock) {
        this.productRepository = productRepository;
        this.productEventPublisher = productEventPublisher;
        this.clock = clock;
    }

    @Override
    public Product execute(ChangePriceCommand command) {
        var product = productRepository.findById(command.productId())
                .orElseThrow(() -> new ProductNotFoundException(command.productId().value().toString()));

        var newPrice = Money.of(command.amount(), command.currency());
        product.changePrice(newPrice, command.reason(), command.actorId(), clock.instant());

        var events = product.pullDomainEvents(); // PriceChanged solo si PUBLICADO
        var saved = productRepository.save(product);
        productEventPublisher.publish(events);
        return saved;
    }
}

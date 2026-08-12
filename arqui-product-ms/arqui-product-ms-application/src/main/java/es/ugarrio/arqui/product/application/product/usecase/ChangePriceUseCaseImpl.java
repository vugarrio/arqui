package es.ugarrio.arqui.product.application.product.usecase;

import es.ugarrio.arqui.product.application.port.in.product.ChangePriceUseCase;
import es.ugarrio.arqui.product.application.port.out.messaging.ProductEventPublisher;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.application.product.command.ChangePriceCommand;
import es.ugarrio.arqui.product.domain.exception.ProductNotFoundException;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.Product;

import lombok.extern.slf4j.Slf4j;

import java.time.Clock;

// Sin @Service/@Transactional: bean y frontera transaccional en bootstrap (patron user-ms).
@Slf4j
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
        log.debug("[ChangePrice] IN  productId={} amount={} currency={} reason={}",
                command.productId().value(), command.amount(), command.currency(), command.reason());

        var product = productRepository.findById(command.productId())
                .orElseThrow(() -> new ProductNotFoundException(command.productId().value().toString()));

        var oldPrice = product.currentPrice();
        var newPrice = Money.of(command.amount(), command.currency());
        product.changePrice(newPrice, command.reason(), command.actorId(), clock.instant());

        var events = product.pullDomainEvents(); // PriceChanged solo si PUBLICADO
        var saved = productRepository.save(product);
        productEventPublisher.publish(events);
        log.info("Precio de producto {} actualizado: {} {} → {} {}",
                saved.id().value(),
                oldPrice.amount(), oldPrice.currency(),
                newPrice.amount(), newPrice.currency());
        log.debug("[ChangePrice] OUT productId={}", saved.id().value());
        return saved;
    }
}

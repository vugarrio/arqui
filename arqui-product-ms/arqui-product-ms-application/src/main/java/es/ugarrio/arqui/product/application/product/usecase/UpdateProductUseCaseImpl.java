package es.ugarrio.arqui.product.application.product.usecase;

import es.ugarrio.arqui.product.application.port.in.product.UpdateProductUseCase;
import es.ugarrio.arqui.product.application.port.out.messaging.ProductEventPublisher;
import es.ugarrio.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.application.product.command.UpdateProductCommand;
import es.ugarrio.arqui.product.application.product.result.ProductWithWarnings;
import es.ugarrio.arqui.product.domain.exception.ProductNotFoundException;
import es.ugarrio.arqui.product.domain.model.DigitalAssetRef;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.ProductStatus;

import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.util.List;

// Sin @Service/@Transactional: bean y frontera transaccional en bootstrap (patron user-ms).
@Slf4j
public class UpdateProductUseCaseImpl implements UpdateProductUseCase {

    private final ProductRepository productRepository;
    private final MasterdataReplicaRepository masterdataReplicaRepository;
    private final ProductEventPublisher productEventPublisher;
    private final Clock clock;

    public UpdateProductUseCaseImpl(ProductRepository productRepository,
                                    MasterdataReplicaRepository masterdataReplicaRepository,
                                    ProductEventPublisher productEventPublisher,
                                    Clock clock) {
        this.productRepository = productRepository;
        this.masterdataReplicaRepository = masterdataReplicaRepository;
        this.productEventPublisher = productEventPublisher;
        this.clock = clock;
    }

    @Override
    public ProductWithWarnings execute(UpdateProductCommand command) {
        log.debug("[UpdateProduct] IN  productId={} name={}", command.productId().value(), command.name());

        var product = productRepository.findById(command.productId())
                .orElseThrow(() -> new ProductNotFoundException(command.productId().value().toString()));

        var refs = new MasterdataRefs(command.categoryId(), command.brandId(), command.taxRateId());
        var verification = masterdataReplicaRepository.verify(refs);
        var assetRef = command.digitalAssetRef() == null ? null : new DigitalAssetRef(command.digitalAssetRef());

        // En PUBLICADO valida completitud (I-4) y emite ProductUpdated; en BORRADOR solo aplica.
        product.updateDetails(command.name(), command.description(), command.mainImageUrl(),
                refs, assetRef, verification, clock.instant());

        var events = product.pullDomainEvents();
        var saved = productRepository.save(product);
        productEventPublisher.publish(events); // misma tx: el adapter escribe outbox

        // I-6 blanda: los avisos solo aplican en borrador (en PUBLICADO ya habria fallado).
        var warnings = saved.status() instanceof ProductStatus.Draft
                ? verification.unknownRefs()
                : List.<String>of();
        log.debug("[UpdateProduct] OUT productId={}", saved.id().value());
        return new ProductWithWarnings(saved, warnings);
    }
}

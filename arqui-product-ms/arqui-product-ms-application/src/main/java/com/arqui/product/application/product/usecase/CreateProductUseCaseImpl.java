package com.arqui.product.application.product.usecase;

import com.arqui.product.application.port.in.product.CreateProductUseCase;
import com.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import com.arqui.product.application.port.out.persistence.ProductRepository;
import com.arqui.product.application.product.command.CreateProductCommand;
import com.arqui.product.application.product.result.ProductWithWarnings;
import com.arqui.product.domain.exception.DuplicateSkuException;
import com.arqui.product.domain.model.DigitalAssetRef;
import com.arqui.product.domain.model.MasterdataRefs;
import com.arqui.product.domain.model.Money;
import com.arqui.product.domain.model.Product;
import com.arqui.product.domain.model.Sku;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;

// NO usar @Service ni @Transactional aqui: capa de aplicacion pura.
// El bean y la frontera transaccional se declaran en bootstrap (BeanConfiguration), patron user-ms.
public class CreateProductUseCaseImpl implements CreateProductUseCase {

    private static final Logger log = LoggerFactory.getLogger(CreateProductUseCaseImpl.class);

    private final ProductRepository productRepository;
    private final MasterdataReplicaRepository masterdataReplicaRepository;
    private final Clock clock;

    public CreateProductUseCaseImpl(ProductRepository productRepository,
                                    MasterdataReplicaRepository masterdataReplicaRepository,
                                    Clock clock) {
        this.productRepository = productRepository;
        this.masterdataReplicaRepository = masterdataReplicaRepository;
        this.clock = clock;
    }

    @Override
    public ProductWithWarnings execute(CreateProductCommand command) {
        log.debug("[CreateProduct] IN  sku={} name={} type={}", command.sku(), command.name(), command.type());

        var sku = Sku.of(command.sku());
        if (productRepository.existsBySku(sku)) {
            throw new DuplicateSkuException(sku.value()); // I-2
        }

        var refs = new MasterdataRefs(command.categoryId(), command.brandId(), command.taxRateId());
        var verification = masterdataReplicaRepository.verify(refs); // I-6 blanda: aviso, no rechazo

        var assetRef = command.digitalAssetRef() == null ? null : new DigitalAssetRef(command.digitalAssetRef());
        var initialPrice = Money.of(command.initialPriceAmount(), command.initialPriceCurrency());

        var product = Product.createDraft(sku, command.name(), command.type(), command.description(),
                refs, command.mainImageUrl(), assetRef, initialPrice, command.actorId(), clock.instant());

        var saved = productRepository.save(product);
        log.debug("[CreateProduct] OUT productId={} sku={}", saved.id().value(), saved.sku().value());
        return new ProductWithWarnings(saved, verification.unknownRefs());
    }
}

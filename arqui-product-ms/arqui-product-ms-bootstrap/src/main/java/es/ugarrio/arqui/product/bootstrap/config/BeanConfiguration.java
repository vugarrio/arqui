package es.ugarrio.arqui.product.bootstrap.config;

import es.ugarrio.arqui.product.application.port.in.product.ChangePriceUseCase;
import es.ugarrio.arqui.product.application.port.in.product.CreateProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.DiscontinueProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.GetProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.GetPublishedProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.PublishProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.SearchProductsUseCase;
import es.ugarrio.arqui.product.application.port.in.product.SearchPublishedProductsUseCase;
import es.ugarrio.arqui.product.application.port.in.product.UpdateProductUseCase;
import es.ugarrio.arqui.product.application.port.out.messaging.ProductEventPublisher;
import es.ugarrio.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.application.product.usecase.ChangePriceUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.CreateProductUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.DiscontinueProductUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.GetProductUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.GetPublishedProductUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.PublishProductUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.SearchProductsUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.SearchPublishedProductsUseCaseImpl;
import es.ugarrio.arqui.product.application.product.usecase.UpdateProductUseCaseImpl;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;
import org.springframework.transaction.interceptor.MatchAlwaysTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.time.Clock;

/**
 * Composition root: los XxxUseCaseImpl de application no llevan @Service ni
 * @Transactional — aquí se declaran como beans y aquí se les pone la FRONTERA
 * TRANSACCIONAL con el proxy de {@link #transactional}. En los casos de uso mutadores
 * la transacción cubre el save del agregado + la escritura de la outbox (mismo commit:
 * sin esto la atomicidad agregado+outbox sería solo una frase en el diseño).
 */
@Configuration
public class BeanConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    // -------------------------------------------------- comandos (transaccionales)

    @Bean
    public CreateProductUseCase createProductUseCase(ProductRepository productRepository,
                                                     MasterdataReplicaRepository masterdataReplicaRepository,
                                                     Clock clock,
                                                     PlatformTransactionManager transactionManager) {
        return transactional(new CreateProductUseCaseImpl(productRepository, masterdataReplicaRepository, clock),
                CreateProductUseCase.class, transactionManager);
    }

    @Bean
    public UpdateProductUseCase updateProductUseCase(ProductRepository productRepository,
                                                     MasterdataReplicaRepository masterdataReplicaRepository,
                                                     ProductEventPublisher productEventPublisher,
                                                     Clock clock,
                                                     PlatformTransactionManager transactionManager) {
        return transactional(
                new UpdateProductUseCaseImpl(productRepository, masterdataReplicaRepository,
                        productEventPublisher, clock),
                UpdateProductUseCase.class, transactionManager);
    }

    @Bean
    public PublishProductUseCase publishProductUseCase(ProductRepository productRepository,
                                                       MasterdataReplicaRepository masterdataReplicaRepository,
                                                       ProductEventPublisher productEventPublisher,
                                                       Clock clock,
                                                       PlatformTransactionManager transactionManager) {
        return transactional(
                new PublishProductUseCaseImpl(productRepository, masterdataReplicaRepository,
                        productEventPublisher, clock),
                PublishProductUseCase.class, transactionManager);
    }

    @Bean
    public ChangePriceUseCase changePriceUseCase(ProductRepository productRepository,
                                                 ProductEventPublisher productEventPublisher,
                                                 Clock clock,
                                                 PlatformTransactionManager transactionManager) {
        return transactional(new ChangePriceUseCaseImpl(productRepository, productEventPublisher, clock),
                ChangePriceUseCase.class, transactionManager);
    }

    @Bean
    public DiscontinueProductUseCase discontinueProductUseCase(ProductRepository productRepository,
                                                               ProductEventPublisher productEventPublisher,
                                                               Clock clock,
                                                               PlatformTransactionManager transactionManager) {
        return transactional(new DiscontinueProductUseCaseImpl(productRepository, productEventPublisher, clock),
                DiscontinueProductUseCase.class, transactionManager);
    }

    // ------------------------------------------------------- consultas (sin proxy)

    @Bean
    public GetProductUseCase getProductUseCase(ProductRepository productRepository) {
        return new GetProductUseCaseImpl(productRepository);
    }

    @Bean
    public SearchProductsUseCase searchProductsUseCase(ProductRepository productRepository) {
        return new SearchProductsUseCaseImpl(productRepository);
    }

    @Bean
    public GetPublishedProductUseCase getPublishedProductUseCase(ProductRepository productRepository) {
        return new GetPublishedProductUseCaseImpl(productRepository);
    }

    @Bean
    public SearchPublishedProductsUseCase searchPublishedProductsUseCase(ProductRepository productRepository) {
        return new SearchPublishedProductsUseCaseImpl(productRepository);
    }

    // ------------------------------------------------------------------ privados

    /**
     * Envuelve el caso de uso en un proxy con {@link TransactionInterceptor}
     * (PROPAGATION_REQUIRED): equivale a @Transactional en cada método del port,
     * sin acoplar application a Spring.
     */
    private static <T> T transactional(T target, Class<T> port, PlatformTransactionManager transactionManager) {
        var attributeSource = new MatchAlwaysTransactionAttributeSource();
        attributeSource.setTransactionAttribute(
                new DefaultTransactionAttribute(TransactionDefinition.PROPAGATION_REQUIRED));
        var proxyFactory = new ProxyFactory(target);
        proxyFactory.setInterfaces(port);
        proxyFactory.addAdvice(new TransactionInterceptor(transactionManager, attributeSource));
        return port.cast(proxyFactory.getProxy());
    }
}

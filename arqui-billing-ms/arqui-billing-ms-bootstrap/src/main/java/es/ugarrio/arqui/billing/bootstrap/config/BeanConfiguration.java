package es.ugarrio.arqui.billing.bootstrap.config;

import es.ugarrio.arqui.billing.application.invoicing.usecase.IssueInvoiceUseCaseImpl;
import es.ugarrio.arqui.billing.application.port.in.GetInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.IssueInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.ListInvoicesUseCase;
import es.ugarrio.arqui.billing.application.port.in.RenderInvoicePdfUseCase;
import es.ugarrio.arqui.billing.application.port.out.InvoiceNumberSequence;
import es.ugarrio.arqui.billing.application.port.out.InvoicePdfRenderer;
import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;
import es.ugarrio.arqui.billing.application.port.out.ProcessedEventRepository;
import es.ugarrio.arqui.billing.application.port.out.SellerInfoProvider;
import es.ugarrio.arqui.billing.application.query.usecase.GetInvoiceUseCaseImpl;
import es.ugarrio.arqui.billing.application.query.usecase.ListInvoicesUseCaseImpl;
import es.ugarrio.arqui.billing.application.query.usecase.RenderInvoicePdfUseCaseImpl;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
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
 * TRANSACCIONAL. En la emisión la transacción cubre número (FOR UPDATE) + factura +
 * processed_events: el rollback de cualquier paso deshace todo — sin esto, I-1
 * (numeración sin huecos) e I-7 (idempotencia) serían solo frases del diseño.
 */
@Configuration
@EnableConfigurationProperties(BillingSellerProperties.class)
public class BeanConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /** El emisor vigente sale de la configuración tipada (F4B-A5). */
    @Bean
    public SellerInfoProvider sellerInfoProvider(BillingSellerProperties properties) {
        var snapshot = new SellerSnapshot(properties.legalName(), properties.taxId(), properties.address());
        return () -> snapshot;
    }

    // -------------------------------------------------- emisión (transaccional)

    @Bean
    public IssueInvoiceUseCase issueInvoiceUseCase(InvoiceRepository invoiceRepository,
                                                   InvoiceNumberSequence invoiceNumberSequence,
                                                   ProcessedEventRepository processedEventRepository,
                                                   SellerInfoProvider sellerInfoProvider,
                                                   Clock clock,
                                                   PlatformTransactionManager transactionManager) {
        return transactional(
                new IssueInvoiceUseCaseImpl(invoiceRepository, invoiceNumberSequence,
                        processedEventRepository, sellerInfoProvider, clock),
                IssueInvoiceUseCase.class, transactionManager);
    }

    // ------------------------------------------------------- consultas (sin proxy)

    @Bean
    public GetInvoiceUseCase getInvoiceUseCase(InvoiceRepository invoiceRepository) {
        return new GetInvoiceUseCaseImpl(invoiceRepository);
    }

    @Bean
    public ListInvoicesUseCase listInvoicesUseCase(InvoiceRepository invoiceRepository) {
        return new ListInvoicesUseCaseImpl(invoiceRepository);
    }

    @Bean
    public RenderInvoicePdfUseCase renderInvoicePdfUseCase(GetInvoiceUseCase getInvoiceUseCase,
                                                           InvoicePdfRenderer invoicePdfRenderer) {
        return new RenderInvoicePdfUseCaseImpl(getInvoiceUseCase, invoicePdfRenderer);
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

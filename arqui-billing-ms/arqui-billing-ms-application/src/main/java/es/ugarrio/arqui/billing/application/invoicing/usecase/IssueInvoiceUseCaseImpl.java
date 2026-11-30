package es.ugarrio.arqui.billing.application.invoicing.usecase;

import es.ugarrio.arqui.billing.application.invoicing.command.IssueInvoiceCommand;
import es.ugarrio.arqui.billing.application.port.in.IssueInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.out.InvoiceNumberSequence;
import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;
import es.ugarrio.arqui.billing.application.port.out.ProcessedEventRepository;
import es.ugarrio.arqui.billing.application.port.out.SellerInfoProvider;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.domain.model.InvoiceNumber;

import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;

/**
 * Flujo de emisión (design.md §5.4), pensado para correr en UNA transacción (la frontera
 * la pone bootstrap): dedupe por eventId (I-7) → defensa doble por orderId (I-2) → número de
 * la serie (I-1, FOR UPDATE en el adapter) → issue + save → marcar evento. El rollback
 * de cualquier paso deshace todo: ni número consumido ni evento marcado.
 *
 * La serie sale del año de EMISIÓN en Europe/Madrid (I-8): el edge 31-dic/1-ene se
 * resuelve a favor de la fecha de emisión, no la de pago.
 */
// Sin @Service ni @Transactional: bean y proxy transaccional se declaran en bootstrap,
// para que la transacción cubra número + factura + processed_events en un solo commit.
@Slf4j
public class IssueInvoiceUseCaseImpl implements IssueInvoiceUseCase {

    private static final ZoneId EUROPE_MADRID = ZoneId.of("Europe/Madrid");

    private final InvoiceRepository invoiceRepository;
    private final InvoiceNumberSequence numberSequence;
    private final ProcessedEventRepository processedEvents;
    private final SellerInfoProvider sellerInfoProvider;
    private final Clock clock;

    public IssueInvoiceUseCaseImpl(InvoiceRepository invoiceRepository,
                                   InvoiceNumberSequence numberSequence,
                                   ProcessedEventRepository processedEvents,
                                   SellerInfoProvider sellerInfoProvider,
                                   Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.numberSequence = numberSequence;
        this.processedEvents = processedEvents;
        this.sellerInfoProvider = sellerInfoProvider;
        this.clock = clock;
    }

    @Override
    public Result execute(IssueInvoiceCommand command) {
        if (processedEvents.alreadyProcessed(command.eventId())) {
            log.info("Evento {} ya procesado: reentrega ignorada sin duplicar factura", command.eventId());
            return Result.DUPLICATE_EVENT;
        }
        if (invoiceRepository.existsByOrderId(command.orderId())) {
            // Defensa doble (I-2): otro evento distinto sobre el mismo pedido tampoco duplica.
            processedEvents.markProcessed(command.eventId());
            log.info("Pedido {} ya facturado: evento {} marcado y descartado", command.orderId(), command.eventId());
            return Result.ALREADY_INVOICED;
        }

        Instant issuedAt = clock.instant();
        String series = "F" + Year.now(clock.withZone(EUROPE_MADRID));
        InvoiceNumber number = new InvoiceNumber(series, numberSequence.next(series));

        Invoice invoice = Invoice.issue(
                InvoiceId.generate(), number, command.orderId(), command.userId(),
                issuedAt, command.paidAt(), command.total(), command.taxTotal(),
                command.lines(), command.taxBreakdown(), command.discount(),
                sellerInfoProvider.current());

        invoiceRepository.save(invoice);
        processedEvents.markProcessed(command.eventId());

        log.info("Factura {} emitida para pedido {}: total {} {}, cupón: {}",
                number.formatted(), command.orderId(),
                command.total().amount(), command.total().currency(),
                command.discount() != null ? command.discount().code() : "sin cupón");
        return Result.ISSUED;
    }
}

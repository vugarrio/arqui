package com.arqui.order.infrastructure.scheduling;

import com.arqui.order.application.port.in.order.ExpireOrderUseCase;
import com.arqui.order.application.port.in.order.FindOrdersDueForExpirationUseCase;
import com.arqui.order.domain.shared.OrderId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Poller de expiración (decisión 1 del diseño): cada ~30 s busca pedidos PENDING_PAYMENT
 * con expires_at vencido y expira cada uno en SU PROPIA transacción (ExpireOrderUseCase).
 *
 * Multi-instancia sin claim distribuido: dos instancias pueden intentar expirar el mismo
 * pedido a la vez. El optimistic locking (@Version) las serializa: una gana y la otra choca
 * con OptimisticLockingFailureException en el commit → es el perdedor esperado de la carrera,
 * NO un error. Se trata como no-op (log DEBUG), el pedido lo dejó EXPIRED la instancia ganadora.
 * Un fallo puntual sobre un pedido no corta el barrido de los demás.
 */
@Component
public class OrderExpirationScheduler {

    private static final Logger log = LoggerFactory.getLogger(OrderExpirationScheduler.class);

    private final FindOrdersDueForExpirationUseCase findDue;
    private final ExpireOrderUseCase expireOrder;
    private final int batchSize;

    public OrderExpirationScheduler(FindOrdersDueForExpirationUseCase findDue,
                                    ExpireOrderUseCase expireOrder,
                                    @Value("${order.expiration.batch-size:100}") int batchSize) {
        this.findDue = findDue;
        this.expireOrder = expireOrder;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${order.expiration.poll-delay-ms:30000}")
    public void expireDueOrders() {
        List<OrderId> due = findDue.execute(batchSize);
        if (due.isEmpty()) {
            return;
        }
        int expired = 0;
        for (OrderId orderId : due) {
            try {
                if (expireOrder.execute(orderId)) {
                    expired++;
                }
            } catch (OptimisticLockingFailureException e) {
                // Perdedor esperado de la carrera multi-instancia: otra instancia expiró este
                // pedido primero (@Version). No es un error; el estado final ya es correcto.
                log.debug("Otra instancia expiró el pedido {}: {}", orderId.value(), e.getMessage());
            } catch (RuntimeException e) {
                // Fallo real sobre un pedido: se registra y se sigue con el resto del lote.
                log.warn("No se pudo expirar el pedido {} en este ciclo: {}",
                        orderId.value(), e.getMessage());
            }
        }
        log.info("Expiración: {} candidatos, {} expirados", due.size(), expired);
    }
}

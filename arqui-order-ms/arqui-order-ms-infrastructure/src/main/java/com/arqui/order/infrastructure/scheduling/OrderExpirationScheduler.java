package com.arqui.order.infrastructure.scheduling;

import com.arqui.order.application.port.in.order.ExpireOrderUseCase;
import com.arqui.order.application.port.in.order.FindOrdersDueForExpirationUseCase;
import com.arqui.order.domain.shared.OrderId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Poller de expiración (decisión 1 del diseño): cada ~30 s busca pedidos PENDING_PAYMENT
 * con expires_at vencido y expira cada uno en SU PROPIA transacción (ExpireOrderUseCase).
 *
 * Multi-instancia sin claim distribuido: ExpireOrderUseCase reconsulta el estado y devuelve
 * false como no-op si otra instancia ya lo expiró; @Version resuelve la carrera. Un fallo
 * puntual sobre un pedido no corta el barrido de los demás (se reintenta en el siguiente ciclo).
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
            } catch (RuntimeException e) {
                log.warn("No se pudo expirar el pedido {} en este ciclo: {}",
                        orderId.value(), e.getMessage());
            }
        }
        log.info("Expiración: {} candidatos, {} expirados", due.size(), expired);
    }
}

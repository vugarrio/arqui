package es.ugarrio.arqui.order.bootstrap.it.support;

import es.ugarrio.arqui.order.application.port.in.stock.ReceiveStockUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockItemRepository;
import es.ugarrio.arqui.order.application.stock.command.ReceiveStockCommand;
import es.ugarrio.arqui.order.domain.cart.Cart;
import es.ugarrio.arqui.order.domain.replica.ProductReplica;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import es.ugarrio.arqui.order.domain.stock.StockItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Siembra datos de los IT usando los puertos REALES (adapters Postgres/Redis), no INSERTs
 * a mano: así el test ejercita el mismo camino que producción. El % de IVA lo resuelve el
 * adapter con join a md_tax_rate (sembrada por Liquibase context=local, id 'iva-general').
 */
@Component
public class TestDataSeeder {

    @Autowired
    private ProductReplicaRepository productReplicaRepository;
    @Autowired
    private ReceiveStockUseCase receiveStockUseCase;
    @Autowired
    private StockItemRepository stockItemRepository;
    @Autowired
    private CartRepository cartRepository;

    /** Réplica de un producto físico comprable, con precio PVP (IVA incluido, A-2). */
    public UUID seedPhysicalProduct(String sku, String priceAmount) {
        UUID productId = UUID.randomUUID();
        productReplicaRepository.upsert(new ProductReplica(productId, shortSku(sku), "Producto " + sku,
                ProductType.PHYSICAL, Money.of(new BigDecimal(priceAmount), "EUR"),
                "iva-general", null, null, null, true), Instant.now());
        return productId;
    }

    /** Réplica de un producto digital comprable (con digitalAssetRef). */
    public UUID seedDigitalProduct(String sku, String priceAmount) {
        UUID productId = UUID.randomUUID();
        productReplicaRepository.upsert(new ProductReplica(productId, shortSku(sku), "Digital " + sku,
                ProductType.DIGITAL, Money.of(new BigDecimal(priceAmount), "EUR"),
                "iva-general", null, null, "s3://assets/asset.pdf", true), Instant.now());
        return productId;
    }

    /** El sku es VARCHAR(40) en BD; recorta las etiquetas de test que incrustan un UUID. */
    private static String shortSku(String sku) {
        return sku.length() <= 40 ? sku : sku.substring(0, 40);
    }

    /**
     * Crea el StockItem por el camino real (register + save, como el consumer) y le da
     * existencias vía UC-10 (entrada de gestor). El save del register inserta con @Version;
     * la entrada posterior actualiza — mismo flujo que producción, sin INSERT a mano.
     */
    public void seedStock(UUID productId, int onHand) {
        if (stockItemRepository.findById(productId).isEmpty()) {
            stockItemRepository.save(StockItem.register(productId));
        }
        if (onHand > 0) {
            receiveStockUseCase.execute(new ReceiveStockCommand(productId, onHand, "albaran-test", "gestor-test"));
        }
    }

    /** Siembra el carrito del usuario (cartId = userId en fase 2) con una línea. */
    public void seedCart(UUID userId, UUID productId, int quantity) {
        var cart = Cart.empty(userId.toString());
        cart.addLine(productId, quantity, Instant.now());
        cartRepository.save(cart);
    }

    public void seedCart(UUID userId, java.util.Map<UUID, Integer> lines) {
        var cart = Cart.empty(userId.toString());
        lines.forEach((productId, qty) -> cart.addLine(productId, qty, Instant.now()));
        cartRepository.save(cart);
    }

    /** Anota un cupón en el carrito existente del usuario (UC-16, por el camino real). */
    public void annotateCoupon(UUID userId, String couponCode) {
        var cart = cartRepository.findById(userId.toString()).orElseThrow();
        cart.applyCoupon(couponCode);
        cartRepository.save(cart);
    }
}

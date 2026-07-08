package com.arqui.order.boot.it.support;

import com.arqui.order.application.port.in.stock.ReceiveStockUseCase;
import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import com.arqui.order.application.stock.command.ReceiveStockCommand;
import com.arqui.order.domain.cart.Cart;
import com.arqui.order.domain.replica.ProductReplica;
import com.arqui.order.domain.shared.Money;
import com.arqui.order.domain.shared.ProductType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private CartRepository cartRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** Réplica de un producto físico comprable, con precio PVP (IVA incluido, A-2). */
    public UUID seedPhysicalProduct(String sku, String priceAmount) {
        UUID productId = UUID.randomUUID();
        productReplicaRepository.upsert(new ProductReplica(productId, sku, "Producto " + sku,
                ProductType.PHYSICAL, Money.of(new BigDecimal(priceAmount), "EUR"),
                "iva-general", null, null, null, true), Instant.now());
        return productId;
    }

    /** Réplica de un producto digital comprable (con digitalAssetRef). */
    public UUID seedDigitalProduct(String sku, String priceAmount) {
        UUID productId = UUID.randomUUID();
        productReplicaRepository.upsert(new ProductReplica(productId, sku, "Digital " + sku,
                ProductType.DIGITAL, Money.of(new BigDecimal(priceAmount), "EUR"),
                "iva-general", null, "s3://assets/" + sku + ".pdf", null, true), Instant.now());
        return productId;
    }

    /** Crea el StockItem (a 0) y le da existencias vía UC-10 (entrada de gestor). */
    public void seedStock(UUID productId, int onHand) {
        // El StockItem del físico normalmente nace al consumir ProductPublished; aquí lo
        // creamos con un INSERT directo (mínimo) y luego damos existencias por el use case real.
        jdbcTemplate.update("""
                INSERT INTO stock_item (product_id, on_hand, version, updated_at)
                VALUES (?, 0, 0, now())
                ON CONFLICT (product_id) DO NOTHING
                """, productId);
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
}

package es.ugarrio.arqui.order.infrastructure.persistence.order.entity;

import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Línea de pedido dentro del agregado Order (Spring Data JDBC, colección anidada). Sin id
 * propio en el modelo: su identidad es local al agregado (order_id + seq, keyColumn que
 * Spring Data JDBC mantiene). Snapshot inmutable (I-2): sku, nombre, precio, % IVA congelados.
 */
@Table("order_line")
public record OrderLineEntity(
        @Column("product_id") UUID productId,
        String sku,
        @Column("name") String name,
        @Column("product_type") String productType,
        int quantity,
        @Column("unit_price_amount") BigDecimal unitPriceAmount,
        @Column("unit_price_currency") String unitPriceCurrency,
        @Column("tax_rate_id") String taxRateId,
        @Column("tax_rate_pct") BigDecimal taxRatePct,
        @Column("line_total_amount") BigDecimal lineTotalAmount,
        @Column("line_discount_amount") BigDecimal lineDiscountAmount,
        @Column("digital_asset_ref") String digitalAssetRef) {
}

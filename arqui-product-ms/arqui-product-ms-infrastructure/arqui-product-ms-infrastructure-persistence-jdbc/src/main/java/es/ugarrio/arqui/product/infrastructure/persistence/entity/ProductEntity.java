package es.ugarrio.arqui.product.infrastructure.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Raíz del agregado en persistencia (Spring Data JDBC, orientada al agregado: sin proxies
 * ni lazy-loading). El historial de precios es colección anidada: se guarda y borra con la
 * raíz, coherente con la frontera de consistencia del dominio (I-7).
 *
 * El precio vigente va desnormalizado (precio_vigente_*) para que ficha/listado no joineen
 * con el historial (analysis.md sección 7). created_at lo pone la BD (DEFAULT now()) y no
 * se mapea; updated_at lo fija el adapter en cada save.
 */
@Table("product")
public record ProductEntity(
        @Id UUID id,
        String sku,
        @Column("nombre") String name,
        @Column("descripcion") String description,
        @Column("tipo") String type,
        @Column("estado") String status,
        @Column("categoria_id") String categoryId,
        @Column("marca_id") String brandId,
        @Column("tipo_iva_id") String taxRateId,
        @Column("imagen_principal_url") String mainImageUrl,
        @Column("digital_asset_ref") String digitalAssetRef,
        @Column("precio_vigente_importe") BigDecimal currentPriceAmount,
        @Column("precio_vigente_moneda") String currentPriceCurrency,
        @Column("publicado_en") Instant publishedAt,
        @Column("descatalogado_en") Instant discontinuedAt,
        @Column("motivo_descatalogacion") String discontinuedReason,
        @Version long version,
        @Column("updated_at") Instant updatedAt,
        @MappedCollection(idColumn = "product_id", keyColumn = "seq") List<PricePeriodEntity> priceHistory) {
}

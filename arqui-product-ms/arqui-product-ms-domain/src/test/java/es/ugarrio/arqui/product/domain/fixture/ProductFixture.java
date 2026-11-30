package es.ugarrio.arqui.product.domain.fixture;

import es.ugarrio.arqui.product.domain.model.DigitalAssetRef;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.MasterdataVerification;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductType;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Fixtures del agregado {@link Product} para tests de dominio puro.
 * Cada factoría deja el producto en un estado conocido con una sola línea de setup;
 * los tests solo tocan lo que verifican.
 *
 * Sin Spring, sin Mockito: todo se construye llamando a las factorías reales del dominio.
 */
public final class ProductFixture {

    public static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");
    public static final String AUTHOR = "gestor-cms-1";

    private ProductFixture() {
    }

    public static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    public static Sku sku() {
        return Sku.of("SKU-0001");
    }

    public static MasterdataRefs refs() {
        return new MasterdataRefs("cat-1", "brand-1", "iva-1");
    }

    /** Borrador FÍSICO comercialmente COMPLETO: descripción + imagen presentes. Publicable si masterdata OK. */
    public static Product completePhysicalDraft() {
        return Product.createDraft(
                sku(),
                "Camiseta técnica",
                ProductType.PHYSICAL,
                "Camiseta transpirable para running",
                refs(),
                "https://cdn.arqui.dev/img/camiseta.jpg",
                null,
                eur("29.99"),
                AUTHOR,
                T0);
    }

    /** Borrador DIGITAL completo CON referencia de artefacto: publicable si masterdata OK. */
    public static Product completeDigitalDraft() {
        return Product.createDraft(
                Sku.of("SKU-DIG-1"),
                "Ebook Java 25",
                ProductType.DIGITAL,
                "Guía práctica de Java 25",
                refs(),
                "https://cdn.arqui.dev/img/ebook.jpg",
                new DigitalAssetRef("s3://assets/ebook-java25.pdf"),
                eur("14.99"),
                AUTHOR,
                T0);
    }

    /** Borrador DIGITAL SIN referencia de artefacto: no publicable (I-5). */
    public static Product digitalDraftWithoutAsset() {
        return Product.createDraft(
                Sku.of("SKU-DIG-2"),
                "Ebook incompleto",
                ProductType.DIGITAL,
                "Descripción presente",
                refs(),
                "https://cdn.arqui.dev/img/ebook2.jpg",
                null,
                eur("9.99"),
                AUTHOR,
                T0);
    }

    /** Borrador FÍSICO SIN descripción ni imagen: no publicable (I-4). */
    public static Product incompletePhysicalDraft() {
        return Product.createDraft(
                Sku.of("SKU-INC-1"),
                "Producto a medias",
                ProductType.PHYSICAL,
                null,
                refs(),
                null,
                null,
                eur("5.00"),
                AUTHOR,
                T0);
    }

    /** Producto FÍSICO ya PUBLICADO en T0. */
    public static Product publishedPhysical() {
        var product = completePhysicalDraft();
        product.publish(MasterdataVerification.allKnown(), T0);
        product.pullDomainEvents(); // vacía el evento de publicación para no ensuciar los asserts siguientes
        return product;
    }

    /** Producto FÍSICO ya DESCATALOGADO (terminal). */
    public static Product discontinuedPhysical() {
        var product = publishedPhysical();
        product.discontinue("fin de temporada", T0.plusSeconds(3600));
        product.pullDomainEvents();
        return product;
    }
}

package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.AUTHOR;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.T0;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.eur;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.refs;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.sku;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** UC-01: alta en BORRADOR. Sin evento externo; coherencia tipo/artefacto (I-5) desde el alta. */
@DisplayName("Product.createDraft — UC-01 / I-5 alta")
class ProductCreateDraftTest {

    @Test
    @DisplayName("crea un borrador con estado Draft, precio inicial y una vigencia abierta")
    void createsDraft() {
        var product = Product.createDraft(sku(), "Nombre", ProductType.PHYSICAL, "desc",
                refs(), "https://img", null, eur("29.99"), AUTHOR, T0);

        assertThat(product.status()).isInstanceOf(ProductStatus.Draft.class);
        assertThat(product.id()).isNotNull();
        assertThat(product.currentPrice()).isEqualTo(eur("29.99"));
        assertThat(product.priceHistory()).hasSize(1);
        assertThat(product.priceHistory().getFirst().isCurrent()).isTrue();
        assertThat(product.priceHistory().getFirst().validFrom()).isEqualTo(T0);
    }

    @Test
    @DisplayName("el alta de un borrador NO acumula ningún evento de dominio (el borrador es interno)")
    void draftEmitsNoEvent() {
        var product = Product.createDraft(sku(), "Nombre", ProductType.PHYSICAL, "desc",
                refs(), "https://img", null, eur("29.99"), AUTHOR, T0);
        assertThat(product.pullDomainEvents()).isEmpty();
    }

    @Test
    @DisplayName("un borrador DIGITAL admite referencia de artefacto en el alta")
    void digitalDraftAcceptsAsset() {
        var product = Product.createDraft(Sku.of("SKU-DIG"), "Ebook", ProductType.DIGITAL, "desc",
                refs(), "https://img", new DigitalAssetRef("s3://x"), eur("9.99"), AUTHOR, T0);
        assertThat(product.digitalAssetRef()).isEqualTo(new DigitalAssetRef("s3://x"));
        assertThat(product.type()).isEqualTo(ProductType.DIGITAL);
    }

    @Test
    @DisplayName("un borrador FÍSICO con artefacto digital se rechaza (I-5: físico no lo tiene)")
    void physicalWithAssetRejected() {
        assertThatThrownBy(() -> Product.createDraft(sku(), "Nombre", ProductType.PHYSICAL, "desc",
                refs(), "https://img", new DigitalAssetRef("s3://x"), eur("29.99"), AUTHOR, T0))
                .isInstanceOf(InvalidProductDataException.class)
                .hasMessageContaining("físico no tiene artefacto digital");
    }

    @Test
    @DisplayName("rechaza alta sin SKU / sin nombre / sin tipo / sin refs / sin precio / sin instante")
    void rejectsMissingMandatoryFields() {
        assertThatThrownBy(() -> Product.createDraft(null, "N", ProductType.PHYSICAL, "d",
                refs(), "img", null, eur("1.00"), AUTHOR, T0))
                .isInstanceOf(InvalidProductDataException.class);
        assertThatThrownBy(() -> Product.createDraft(sku(), " ", ProductType.PHYSICAL, "d",
                refs(), "img", null, eur("1.00"), AUTHOR, T0))
                .isInstanceOf(InvalidProductDataException.class);
        assertThatThrownBy(() -> Product.createDraft(sku(), "N", null, "d",
                refs(), "img", null, eur("1.00"), AUTHOR, T0))
                .isInstanceOf(InvalidProductDataException.class);
        assertThatThrownBy(() -> Product.createDraft(sku(), "N", ProductType.PHYSICAL, "d",
                null, "img", null, eur("1.00"), AUTHOR, T0))
                .isInstanceOf(InvalidProductDataException.class);
        assertThatThrownBy(() -> Product.createDraft(sku(), "N", ProductType.PHYSICAL, "d",
                refs(), "img", null, null, AUTHOR, T0))
                .isInstanceOf(InvalidProductDataException.class);
        assertThatThrownBy(() -> Product.createDraft(sku(), "N", ProductType.PHYSICAL, "d",
                refs(), "img", null, eur("1.00"), AUTHOR, null))
                .isInstanceOf(InvalidProductDataException.class);
    }

    @Test
    @DisplayName("admite un borrador incompleto (sin descripción ni imagen): I-4 solo aplica al publicar")
    void allowsIncompleteDraft() {
        var product = Product.createDraft(sku(), "Nombre", ProductType.PHYSICAL, null,
                refs(), null, null, eur("29.99"), AUTHOR, T0);
        assertThat(product.status()).isInstanceOf(ProductStatus.Draft.class);
        assertThat(product.description()).isNull();
        assertThat(product.mainImageUrl()).isNull();
    }
}

package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.event.ProductUpdated;
import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import es.ugarrio.arqui.product.domain.exception.ProductNotPublishableException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.T0;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.completePhysicalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.publishedPhysical;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * UC-02: editar ficha (nunca precio, tipo ni SKU).
 * En BORRADOR: edición interna, sin validar completitud, sin evento.
 * En PUBLICADO: exige mantener la completitud (I-4 "en toda edición posterior") y emite ProductUpdated.
 */
@DisplayName("Product.updateDetails — UC-02")
class ProductUpdateDetailsTest {

    private static final Instant T1 = T0.plusSeconds(3600);
    private static final MasterdataVerification OK = MasterdataVerification.allKnown();

    @Test
    @DisplayName("editar en BORRADOR aplica los cambios y NO emite evento")
    void editDraftNoEvent() {
        var product = completePhysicalDraft();
        product.updateDetails("Nombre nuevo", "desc nueva", "https://img2",
                product.masterdataRefs(), null, OK, T1);

        assertThat(product.name()).isEqualTo("Nombre nuevo");
        assertThat(product.description()).isEqualTo("desc nueva");
        assertThat(product.mainImageUrl()).isEqualTo("https://img2");
        assertThat(product.pullDomainEvents()).isEmpty();
    }

    @Test
    @DisplayName("editar en BORRADOR admite dejar la ficha incompleta (I-4 no aplica todavía)")
    void editDraftAllowsIncomplete() {
        var product = completePhysicalDraft();
        // deja descripción null: en borrador es válido
        product.updateDetails("Nombre", null, null, product.masterdataRefs(), null, OK, T1);
        assertThat(product.description()).isNull();
        assertThat(product.status()).isInstanceOf(ProductStatus.Draft.class);
    }

    @Test
    @DisplayName("editar en PUBLICADO manteniendo la completitud emite ProductUpdated con snapshot")
    void editPublishedEmitsUpdated() {
        var product = publishedPhysical();
        product.updateDetails("Nombre editado", "desc editada", "https://img-nueva",
                product.masterdataRefs(), null, OK, T1);

        var events = product.pullDomainEvents();
        assertThat(events).hasSize(1).first().isInstanceOf(ProductUpdated.class);
        var updated = (ProductUpdated) events.getFirst();
        assertThat(updated.snapshot().name()).isEqualTo("Nombre editado");
        assertThat(updated.occurredOn()).isEqualTo(T1);
    }

    @Test
    @DisplayName("editar en PUBLICADO rompiendo la completitud (sin imagen) → ProductNotPublishableException")
    void editPublishedBreakingCompletenessFails() {
        var product = publishedPhysical();
        var ex = org.assertj.core.api.Assertions.catchThrowableOfType(
                ProductNotPublishableException.class,
                () -> product.updateDetails("Nombre", "desc", null,
                        product.masterdataRefs(), null, OK, T1));
        assertThat(ex.missingRequirements()).contains("imagen principal");
    }

    @Test
    @DisplayName("editar en PUBLICADO con masterdata desconocida (I-6) → carencia bloqueante")
    void editPublishedWithUnknownMasterdataFails() {
        var product = publishedPhysical();
        var verification = new MasterdataVerification(true, false, true);
        assertThatThrownBy(() -> product.updateDetails("N", "desc", "https://img",
                product.masterdataRefs(), null, verification, T1))
                .isInstanceOf(ProductNotPublishableException.class);
    }

    @Test
    @DisplayName("editar exige nombre no vacío en cualquier estado")
    void editRequiresName() {
        var product = completePhysicalDraft();
        assertThatThrownBy(() -> product.updateDetails(" ", "desc", "img",
                product.masterdataRefs(), null, OK, T1))
                .isInstanceOf(InvalidProductDataException.class)
                .hasMessageContaining("nombre");
    }

    @Test
    @DisplayName("editar un producto FÍSICO poniéndole artefacto digital → rechazo (I-5 coherencia)")
    void editPhysicalWithDigitalAssetRejected() {
        var product = completePhysicalDraft();
        assertThatThrownBy(() -> product.updateDetails("N", "desc", "img",
                product.masterdataRefs(), new DigitalAssetRef("s3://x"), OK, T1))
                .isInstanceOf(InvalidProductDataException.class)
                .hasMessageContaining("físico no tiene artefacto digital");
    }
}

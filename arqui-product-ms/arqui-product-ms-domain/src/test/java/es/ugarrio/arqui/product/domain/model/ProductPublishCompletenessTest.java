package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.ProductNotPublishableException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.AUTHOR;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.T0;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.completeDigitalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.completePhysicalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.digitalDraftWithoutAsset;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.eur;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.incompletePhysicalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.refs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * I-4 completitud comercial, I-5 artefacto digital, I-6 masterdata estricta al publicar.
 * La excepción ProductNotPublishableException lleva la LISTA DE CARENCIAS exacta que
 * acaba en el 422 del API — verificamos su contenido, no solo que se lanza.
 */
@DisplayName("Product.publish — I-4 / I-5 / I-6 completitud")
class ProductPublishCompletenessTest {

    private static final Instant T1 = T0.plusSeconds(3600);
    private static final MasterdataVerification OK = MasterdataVerification.allKnown();

    @Nested
    @DisplayName("publicación exitosa")
    class Success {

        @Test
        @DisplayName("un borrador físico completo con masterdata OK se publica")
        void completePhysicalPublishes() {
            var product = completePhysicalDraft();
            assertThatCode(() -> product.publish(OK, T1)).doesNotThrowAnyException();
            assertThat(product.status()).isInstanceOf(ProductStatus.Published.class);
        }

        @Test
        @DisplayName("un borrador digital completo (con artefacto) y masterdata OK se publica")
        void completeDigitalPublishes() {
            var product = completeDigitalDraft();
            assertThatCode(() -> product.publish(OK, T1)).doesNotThrowAnyException();
            assertThat(product.status()).isInstanceOf(ProductStatus.Published.class);
        }
    }

    @Nested
    @DisplayName("carencias que impiden publicar (I-4)")
    class Incomplete {

        @Test
        @DisplayName("sin descripción ni imagen → carencias 'descripción' e 'imagen principal', sigue en BORRADOR")
        void missingDescriptionAndImage() {
            var product = incompletePhysicalDraft();
            var ex = catchThrowableOfType(ProductNotPublishableException.class,
                    () -> product.publish(OK, T1));

            assertThat(ex.missingRequirements())
                    .containsExactly("descripción", "imagen principal");
            assertThat(product.status()).isInstanceOf(ProductStatus.Draft.class); // no cambió de estado
        }

        @Test
        @DisplayName("sin imagen principal → única carencia 'imagen principal'")
        void missingOnlyImage() {
            var product = Product.createDraft(new Sku("SKU-NOIMG"),
                    "Nombre", ProductType.PHYSICAL, "descripción presente",
                    refs(), null, null, eur("10.00"), AUTHOR, T0);
            var ex = catchThrowableOfType(ProductNotPublishableException.class,
                    () -> product.publish(OK, T1));
            assertThat(ex.missingRequirements()).containsExactly("imagen principal");
        }
    }

    @Nested
    @DisplayName("artefacto digital (I-5)")
    class DigitalAsset {

        @Test
        @DisplayName("un digital sin artefacto → carencia de artefacto de entrega (I-5)")
        void digitalWithoutAssetBlocks() {
            var product = digitalDraftWithoutAsset();
            var ex = catchThrowableOfType(ProductNotPublishableException.class,
                    () -> product.publish(OK, T1));
            assertThat(ex.missingRequirements())
                    .anyMatch(s -> s.contains("artefacto de entrega digital"));
            assertThat(product.status()).isInstanceOf(ProductStatus.Draft.class);
        }
    }

    @Nested
    @DisplayName("masterdata estricta al publicar (I-6)")
    class MasterdataStrict {

        @Test
        @DisplayName("referencia de categoría inexistente en la réplica → carencia bloqueante")
        void unknownCategoryBlocks() {
            var product = completePhysicalDraft();
            var verification = new MasterdataVerification(false, true, true);
            var ex = catchThrowableOfType(ProductNotPublishableException.class,
                    () -> product.publish(verification, T1));
            assertThat(ex.missingRequirements())
                    .anyMatch(s -> s.contains("categoría desconocida"));
            assertThat(product.status()).isInstanceOf(ProductStatus.Draft.class);
        }

        @Test
        @DisplayName("varias referencias desconocidas → todas aparecen en las carencias")
        void multipleUnknownRefsBlock() {
            var product = completePhysicalDraft();
            var verification = new MasterdataVerification(false, false, false);
            var ex = catchThrowableOfType(ProductNotPublishableException.class,
                    () -> product.publish(verification, T1));
            assertThat(ex.missingRequirements())
                    .anyMatch(s -> s.contains("categoría"))
                    .anyMatch(s -> s.contains("marca"))
                    .anyMatch(s -> s.contains("tipo de IVA"));
        }

        @Test
        @DisplayName("carencias combinadas: I-4 + I-5 + I-6 se acumulan en la misma lista y en orden")
        void combinedMissing() {
            // digital sin descripción, sin imagen, sin artefacto y con categoría desconocida
            var product = Product.createDraft(new Sku("SKU-COMBO"), "Nombre", ProductType.DIGITAL,
                    null, refs(), null, null, eur("10.00"), AUTHOR, T0);
            var verification = new MasterdataVerification(false, true, true);
            var ex = catchThrowableOfType(ProductNotPublishableException.class,
                    () -> product.publish(verification, T1));
            // orden real del código: descripción, imagen principal, artefacto digital, luego unknownRefs
            assertThat(ex.missingRequirements())
                    .containsExactly(
                            "descripción",
                            "imagen principal",
                            "referencia de artefacto de entrega digital (I-5)",
                            "categoría desconocida en la réplica de masterdata");
        }
    }

    @Test
    @DisplayName("publicar exige la verificación de masterdata (no puede ser nula)")
    void publishRequiresVerification() {
        var product = completePhysicalDraft();
        assertThatThrownBy(() -> product.publish(null, T1))
                .isInstanceOf(RuntimeException.class);
    }
}

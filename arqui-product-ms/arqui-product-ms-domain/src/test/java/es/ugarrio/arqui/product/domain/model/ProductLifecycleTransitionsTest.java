package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductStateException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.T0;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.completePhysicalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.discontinuedPhysical;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.eur;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.publishedPhysical;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * I-3: transiciones de estado. BORRADOR→PUBLICADO, PUBLICADO→DESCATALOGADO.
 * DESCATALOGADO es terminal: no se edita, no se repone, no cambia de precio.
 * Aquí se cubren TODAS las transiciones válidas e inválidas.
 */
@DisplayName("Product ciclo de vida — I-3 transiciones")
class ProductLifecycleTransitionsTest {

    private static final Instant T1 = T0.plusSeconds(3600);
    private static final MasterdataVerification OK = MasterdataVerification.allKnown();

    @Nested
    @DisplayName("transiciones VÁLIDAS")
    class Valid {

        @Test
        @DisplayName("BORRADOR → PUBLICADO (completo + masterdata OK)")
        void draftToPublished() {
            var product = completePhysicalDraft();
            product.publish(OK, T1);
            assertThat(product.status()).isInstanceOf(ProductStatus.Published.class);
            assertThat(((ProductStatus.Published) product.status()).publishedAt()).isEqualTo(T1);
        }

        @Test
        @DisplayName("PUBLICADO → DESCATALOGADO (terminal)")
        void publishedToDiscontinued() {
            var product = publishedPhysical();
            product.discontinue("fin de stock", T1);
            assertThat(product.status()).isInstanceOf(ProductStatus.Discontinued.class);
            var discontinued = (ProductStatus.Discontinued) product.status();
            assertThat(discontinued.reason()).isEqualTo("fin de stock");
            assertThat(discontinued.discontinuedAt()).isEqualTo(T1);
        }

        @Test
        @DisplayName("descatalogar admite motivo nulo (opcional en UC-05)")
        void discontinueAllowsNullReason() {
            var product = publishedPhysical();
            assertThatCode(() -> product.discontinue(null, T1)).doesNotThrowAnyException();
            assertThat(((ProductStatus.Discontinued) product.status()).reason()).isNull();
        }
    }

    @Nested
    @DisplayName("transiciones INVÁLIDAS")
    class Invalid {

        @Test
        @DisplayName("publicar dos veces → InvalidProductStateException")
        void publishTwice() {
            var product = publishedPhysical();
            assertThatThrownBy(() -> product.publish(OK, T1))
                    .isInstanceOf(InvalidProductStateException.class)
                    .hasMessageContaining("ya está publicado");
        }

        @Test
        @DisplayName("publicar un producto descatalogado → no se repone (terminal)")
        void publishDiscontinued() {
            var product = discontinuedPhysical();
            assertThatThrownBy(() -> product.publish(OK, T1))
                    .isInstanceOf(InvalidProductStateException.class)
                    .hasMessageContaining("no se repone");
        }

        @Test
        @DisplayName("descatalogar un BORRADOR → un borrador no se descataloga")
        void discontinueDraft() {
            var product = completePhysicalDraft();
            assertThatThrownBy(() -> product.discontinue("x", T1))
                    .isInstanceOf(InvalidProductStateException.class)
                    .hasMessageContaining("Solo se descataloga un producto publicado");
        }

        @Test
        @DisplayName("descatalogar dos veces → ya está descatalogado")
        void discontinueTwice() {
            var product = discontinuedPhysical();
            assertThatThrownBy(() -> product.discontinue("x", T1))
                    .isInstanceOf(InvalidProductStateException.class)
                    .hasMessageContaining("ya está descatalogado");
        }

        @Test
        @DisplayName("editar un producto DESCATALOGADO → estado terminal, no se edita")
        void editDiscontinued() {
            var product = discontinuedPhysical();
            assertThatThrownBy(() -> product.updateDetails("Nuevo", "desc", "https://img",
                    product.masterdataRefs(), null, OK, T1))
                    .isInstanceOf(InvalidProductStateException.class)
                    .hasMessageContaining("descatalogado no se edita");
        }

        @Test
        @DisplayName("cambiar precio de un producto DESCATALOGADO → terminal, no cambia de precio")
        void changePriceDiscontinued() {
            var product = discontinuedPhysical();
            assertThatThrownBy(() -> product.changePrice(eur("19.99"), "rebaja", "u1", T1))
                    .isInstanceOf(InvalidProductStateException.class)
                    .hasMessageContaining("no cambia de precio");
        }
    }

    @Nested
    @DisplayName("cambio de precio SÍ permitido en BORRADOR y PUBLICADO (no es transición de estado)")
    class PriceChangeAllowedStates {

        @Test
        @DisplayName("cambiar precio en BORRADOR es válido (edición interna, sin evento)")
        void changePriceInDraft() {
            var product = completePhysicalDraft();
            product.changePrice(eur("19.99"), "ajuste", "u1", T1);
            assertThat(product.currentPrice()).isEqualTo(eur("19.99"));
            assertThat(product.pullDomainEvents()).isEmpty(); // sin PriceChanged en borrador
        }

        @Test
        @DisplayName("cambiar precio en PUBLICADO es válido (con evento)")
        void changePriceInPublished() {
            var product = publishedPhysical();
            product.changePrice(eur("19.99"), "rebaja", "u1", T1);
            assertThat(product.currentPrice()).isEqualTo(eur("19.99"));
        }
    }
}

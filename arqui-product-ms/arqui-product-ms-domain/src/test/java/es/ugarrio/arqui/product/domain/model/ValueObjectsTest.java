package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.eur;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** VOs de soporte: MasterdataRefs, DigitalAssetRef, ProductId, ProductStatus. */
@DisplayName("Value Objects de soporte")
class ValueObjectsTest {

    @Nested
    @DisplayName("MasterdataRefs — ids lógicos obligatorios")
    class MasterdataRefsTest {

        @Test
        @DisplayName("acepta los tres ids no en blanco")
        void acceptsAllPresent() {
            var refs = new MasterdataRefs("cat-1", "brand-1", "iva-1");
            assertThat(refs.categoryId()).isEqualTo("cat-1");
            assertThat(refs.brandId()).isEqualTo("brand-1");
            assertThat(refs.taxRateId()).isEqualTo("iva-1");
        }

        @Test
        @DisplayName("rechaza categoría en blanco")
        void rejectsBlankCategory() {
            assertThatThrownBy(() -> new MasterdataRefs("  ", "brand-1", "iva-1"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("categoría");
        }

        @Test
        @DisplayName("rechaza marca nula")
        void rejectsNullBrand() {
            assertThatThrownBy(() -> new MasterdataRefs("cat-1", null, "iva-1"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("marca");
        }

        @Test
        @DisplayName("rechaza tipo de IVA en blanco")
        void rejectsBlankTaxRate() {
            assertThatThrownBy(() -> new MasterdataRefs("cat-1", "brand-1", ""))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("tipo de IVA");
        }
    }

    @Nested
    @DisplayName("DigitalAssetRef")
    class DigitalAssetRefTest {

        @Test
        @DisplayName("acepta una referencia no vacía")
        void acceptsNonBlank() {
            assertThat(new DigitalAssetRef("s3://x").value()).isEqualTo("s3://x");
        }

        @Test
        @DisplayName("rechaza valor en blanco")
        void rejectsBlank() {
            assertThatThrownBy(() -> new DigitalAssetRef("   "))
                    .isInstanceOf(InvalidProductDataException.class);
        }
    }

    @Nested
    @DisplayName("ProductId")
    class ProductIdTest {

        @Test
        @DisplayName("newId genera identidades distintas (UUID v7)")
        void newIdIsUnique() {
            assertThat(ProductId.newId()).isNotEqualTo(ProductId.newId());
        }

        @Test
        @DisplayName("of parsea un UUID válido")
        void ofParsesValid() {
            var raw = "018f4e2a-0000-7000-8000-000000000000";
            assertThat(ProductId.of(raw).value().toString()).isEqualTo(raw);
        }

        @Test
        @DisplayName("of rechaza un UUID mal formado")
        void ofRejectsMalformed() {
            assertThatThrownBy(() -> ProductId.of("no-es-uuid"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("inválido");
        }
    }

    @Nested
    @DisplayName("ProductStatus — estados sellados")
    class ProductStatusTest {

        @Test
        @DisplayName("Published exige fecha de publicación")
        void publishedRequiresDate() {
            assertThatThrownBy(() -> new ProductStatus.Published(null))
                    .isInstanceOf(InvalidProductDataException.class);
        }

        @Test
        @DisplayName("Discontinued exige fecha; el motivo es opcional")
        void discontinuedRequiresDateReasonOptional() {
            assertThatThrownBy(() -> new ProductStatus.Discontinued(null, "x"))
                    .isInstanceOf(InvalidProductDataException.class);
            // motivo null permitido (UC-05)
            assertThat(new ProductStatus.Discontinued(Instant.now(), null).reason()).isNull();
        }
    }

    @Nested
    @DisplayName("PricePeriod — vigencia dentro del historial (I-7)")
    class PricePeriodTest {

        @Test
        @DisplayName("una vigencia abierta (validTo null) es la vigente")
        void openPeriodIsCurrent() {
            var period = new PricePeriod(eur("10.00"), Instant.now(), null, "alta", "u1");
            assertThat(period.isCurrent()).isTrue();
        }

        @Test
        @DisplayName("una vigencia cerrada no es la vigente")
        void closedPeriodNotCurrent() {
            var from = Instant.now();
            var period = new PricePeriod(eur("10.00"), from, from.plusSeconds(60), "cambio", "u1");
            assertThat(period.isCurrent()).isFalse();
        }

        @Test
        @DisplayName("rechaza cerrar la vigencia antes de abrirla (I-7)")
        void rejectsClosingBeforeOpening() {
            var from = Instant.now();
            assertThatThrownBy(() -> new PricePeriod(eur("10.00"), from, from.minusSeconds(1), "x", "u1"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("antes de abrirse");
        }

        @Test
        @DisplayName("exige motivo y autor")
        void requiresReasonAndAuthor() {
            var from = Instant.now();
            assertThatThrownBy(() -> new PricePeriod(eur("10.00"), from, null, " ", "u1"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("motivo");
            assertThatThrownBy(() -> new PricePeriod(eur("10.00"), from, null, "alta", null))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("autor");
        }
    }

    @Nested
    @DisplayName("MasterdataVerification — I-6")
    class MasterdataVerificationTest {

        @Test
        @DisplayName("allKnown resuelve todo y no reporta carencias")
        void allKnownHasNoUnknowns() {
            var v = MasterdataVerification.allKnown();
            assertThat(v.allResolved()).isTrue();
            assertThat(v.unknownRefs()).isEmpty();
        }

        @Test
        @DisplayName("reporta cada referencia desconocida por separado")
        void reportsEachUnknown() {
            var v = new MasterdataVerification(false, false, false);
            assertThat(v.allResolved()).isFalse();
            assertThat(v.unknownRefs())
                    .hasSize(3)
                    .anyMatch(s -> s.contains("categoría"))
                    .anyMatch(s -> s.contains("marca"))
                    .anyMatch(s -> s.contains("tipo de IVA"));
        }

        @Test
        @DisplayName("con solo una desconocida, reporta solo esa")
        void reportsOnlyTheUnknownOne() {
            var v = new MasterdataVerification(true, false, true);
            assertThat(v.unknownRefs())
                    .hasSize(1)
                    .allMatch(s -> s.contains("marca"));
        }
    }
}

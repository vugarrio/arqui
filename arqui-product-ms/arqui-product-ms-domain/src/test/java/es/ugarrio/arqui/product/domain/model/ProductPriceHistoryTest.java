package es.ugarrio.arqui.product.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.T0;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.completePhysicalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.eur;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.publishedPhysical;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * I-7: en todo momento hay como máximo un precio vigente; el historial no tiene huecos
 * ni solapes y solo crece. Tras N changePrice, el precio vigente = último.
 */
@DisplayName("Product historial de precios — I-7")
class ProductPriceHistoryTest {

    @Test
    @DisplayName("tras N cambios: N+1 vigencias, sin huecos ni solapes, solo la última abierta")
    void historyGrowsWithoutGapsOrOverlaps() {
        var product = publishedPhysical(); // 1 vigencia inicial (abierta) en T0
        var t1 = T0.plusSeconds(3600);
        var t2 = T0.plusSeconds(7200);
        var t3 = T0.plusSeconds(10800);

        product.changePrice(eur("19.99"), "rebaja 1", "u1", t1);
        product.changePrice(eur("24.99"), "subida", "u2", t2);
        product.changePrice(eur("9.99"), "liquidación", "u3", t3);

        List<PricePeriod> history = product.priceHistory();
        assertThat(history).hasSize(4); // inicial + 3 cambios

        // exactamente una vigencia abierta y es la última
        assertThat(history.stream().filter(PricePeriod::isCurrent)).hasSize(1);
        assertThat(history.getLast().isCurrent()).isTrue();

        // sin huecos ni solapes: cada validTo cerrado == validFrom del siguiente
        for (int i = 0; i < history.size() - 1; i++) {
            assertThat(history.get(i).validTo())
                    .as("la vigencia %d debe cerrar exactamente cuando abre la %d", i, i + 1)
                    .isEqualTo(history.get(i + 1).validFrom());
        }

        // secuencia temporal de aperturas
        assertThat(history.stream().map(PricePeriod::validFrom))
                .containsExactly(T0, t1, t2, t3);
    }

    @Test
    @DisplayName("el precio vigente es siempre el del último cambio")
    void currentPriceIsLastChange() {
        var product = publishedPhysical();
        product.changePrice(eur("19.99"), "r1", "u1", T0.plusSeconds(60));
        product.changePrice(eur("12.50"), "r2", "u1", T0.plusSeconds(120));
        assertThat(product.currentPrice()).isEqualTo(eur("12.50"));
        assertThat(product.priceHistory().getLast().price()).isEqualTo(eur("12.50"));
    }

    @Test
    @DisplayName("el historial solo crece: un cambio no borra vigencias anteriores")
    void historyOnlyGrows() {
        var product = publishedPhysical();
        int before = product.priceHistory().size();
        product.changePrice(eur("5.00"), "r", "u1", T0.plusSeconds(60));
        assertThat(product.priceHistory()).hasSize(before + 1);
        // la vigencia inicial sigue presente, ahora cerrada
        assertThat(product.priceHistory().getFirst().price()).isEqualTo(eur("29.99"));
        assertThat(product.priceHistory().getFirst().isCurrent()).isFalse();
    }

    @Test
    @DisplayName("el primer cambio cierra la vigencia inicial en el mismo instante en que abre la nueva")
    void firstChangeClosesInitialAtSameInstant() {
        var product = completePhysicalDraft(); // borrador: vigencia inicial abierta en T0
        Instant t1 = T0.plusSeconds(3600);
        product.changePrice(eur("19.99"), "ajuste", "u1", t1);

        assertThat(product.priceHistory().getFirst().validTo()).isEqualTo(t1);
        assertThat(product.priceHistory().getLast().validFrom()).isEqualTo(t1);
        assertThat(product.priceHistory().getLast().validTo()).isNull();
    }

    @Test
    @DisplayName("priceHistory() es inmutable desde fuera del agregado")
    void historyIsUnmodifiable() {
        var product = publishedPhysical();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> product.priceHistory().add(
                                new PricePeriod(eur("1.00"), T0, null, "hack", "atacante")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}

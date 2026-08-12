package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.event.PriceChanged;
import es.ugarrio.arqui.product.domain.event.ProductDiscontinued;
import es.ugarrio.arqui.product.domain.event.ProductEvent;
import es.ugarrio.arqui.product.domain.event.ProductPublished;
import es.ugarrio.arqui.product.domain.event.ProductUpdated;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.T0;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.completePhysicalDraft;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.eur;
import static es.ugarrio.arqui.product.domain.fixture.ProductFixture.publishedPhysical;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Eventos de dominio: cada operación acumula el evento correcto. pullDomainEvents los
 * devuelve y VACÍA. Los snapshots llevan solo ids de masterdata.
 */
@DisplayName("Product eventos de dominio")
class ProductDomainEventsTest {

    private static final Instant T1 = T0.plusSeconds(3600);
    private static final Instant T2 = T0.plusSeconds(7200);
    private static final MasterdataVerification OK = MasterdataVerification.allKnown();

    @Nested
    @DisplayName("qué evento genera cada operación")
    class EventPerOperation {

        @Test
        @DisplayName("la PRIMERA publicación genera ProductPublished (no ProductCreated)")
        void publishGeneratesProductPublished() {
            var product = completePhysicalDraft();
            product.publish(OK, T1);

            var events = product.pullDomainEvents();
            assertThat(events).hasSize(1).first().isInstanceOf(ProductPublished.class);
            var published = (ProductPublished) events.getFirst();
            assertThat(published.occurredOn()).isEqualTo(T1);
            assertThat(published.snapshot().publishedAt()).isEqualTo(T1);
        }

        @Test
        @DisplayName("cambiar precio en PUBLICADO genera PriceChanged con precio anterior y nuevo")
        void changePricePublishedGeneratesPriceChanged() {
            var product = publishedPhysical(); // precio inicial 29.99
            product.changePrice(eur("19.99"), "rebaja", "u1", T1);

            var events = product.pullDomainEvents();
            assertThat(events).hasSize(1).first().isInstanceOf(PriceChanged.class);
            var priceChanged = (PriceChanged) events.getFirst();
            assertThat(priceChanged.previousPrice()).isEqualTo(eur("29.99"));
            assertThat(priceChanged.newPrice()).isEqualTo(eur("19.99"));
            assertThat(priceChanged.reason()).isEqualTo("rebaja");
            assertThat(priceChanged.occurredOn()).isEqualTo(T1);
        }

        @Test
        @DisplayName("cambiar precio en BORRADOR NO genera evento (edición interna)")
        void changePriceDraftGeneratesNoEvent() {
            var product = completePhysicalDraft();
            product.changePrice(eur("19.99"), "ajuste", "u1", T1);
            assertThat(product.pullDomainEvents()).isEmpty();
        }

        @Test
        @DisplayName("editar en PUBLICADO genera ProductUpdated")
        void updatePublishedGeneratesProductUpdated() {
            var product = publishedPhysical();
            product.updateDetails("Nombre nuevo", "desc", "https://img",
                    product.masterdataRefs(), null, OK, T1);
            assertThat(product.pullDomainEvents()).hasSize(1)
                    .first().isInstanceOf(ProductUpdated.class);
        }

        @Test
        @DisplayName("descatalogar genera ProductDiscontinued con motivo")
        void discontinueGeneratesProductDiscontinued() {
            var product = publishedPhysical();
            product.discontinue("fin de vida", T1);

            var events = product.pullDomainEvents();
            assertThat(events).hasSize(1).first().isInstanceOf(ProductDiscontinued.class);
            var discontinued = (ProductDiscontinued) events.getFirst();
            assertThat(discontinued.reason()).isEqualTo("fin de vida");
            assertThat(discontinued.occurredOn()).isEqualTo(T1);
        }
    }

    @Nested
    @DisplayName("pullDomainEvents acumula y vacía")
    class PullSemantics {

        @Test
        @DisplayName("pullDomainEvents devuelve los eventos y deja la lista vacía")
        void pullDrainsEvents() {
            var product = completePhysicalDraft();
            product.publish(OK, T1);

            assertThat(product.pullDomainEvents()).hasSize(1); // primer pull: devuelve
            assertThat(product.pullDomainEvents()).isEmpty();   // segundo pull: ya vacía
        }

        @Test
        @DisplayName("varias operaciones acumulan eventos en orden hasta el pull")
        void accumulatesInOrder() {
            var product = completePhysicalDraft();
            product.publish(OK, T1);                                   // ProductPublished
            product.changePrice(eur("19.99"), "rebaja", "u1", T2);    // PriceChanged
            product.discontinue("fin", T2.plusSeconds(60));           // ProductDiscontinued

            List<ProductEvent> events = product.pullDomainEvents();
            assertThat(events).hasSize(3);
            assertThat(events.get(0)).isInstanceOf(ProductPublished.class);
            assertThat(events.get(1)).isInstanceOf(PriceChanged.class);
            assertThat(events.get(2)).isInstanceOf(ProductDiscontinued.class);
        }

        @Test
        @DisplayName("la lista devuelta por pull es inmutable")
        void pulledListIsImmutable() {
            var product = publishedPhysical();
            product.discontinue("x", T1);
            var events = product.pullDomainEvents();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> events.add(null))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("contenido del snapshot")
    class SnapshotContent {

        @Test
        @DisplayName("el snapshot lleva SOLO ids de masterdata, nunca datos expandidos")
        void snapshotCarriesOnlyMasterdataIds() {
            var product = completePhysicalDraft();
            product.publish(OK, T1);
            var published = (ProductPublished) product.pullDomainEvents().getFirst();

            var refs = published.snapshot().masterdataRefs();
            assertThat(refs.categoryId()).isEqualTo("cat-1");
            assertThat(refs.brandId()).isEqualTo("brand-1");
            assertThat(refs.taxRateId()).isEqualTo("iva-1");
            // el snapshot expone MasterdataRefs (ids), no nombres ni porcentajes de IVA
            assertThat(refs).isInstanceOf(MasterdataRefs.class);
        }

        @Test
        @DisplayName("el snapshot de publicación refleja precio, sku, tipo e id del producto")
        void snapshotReflectsBusinessData() {
            var product = completePhysicalDraft();
            product.publish(OK, T1);
            var snapshot = ((ProductPublished) product.pullDomainEvents().getFirst()).snapshot();

            assertThat(snapshot.productId()).isEqualTo(product.id());
            assertThat(snapshot.sku()).isEqualTo(product.sku());
            assertThat(snapshot.type()).isEqualTo(ProductType.PHYSICAL);
            assertThat(snapshot.price()).isEqualTo(eur("29.99"));
        }
    }
}

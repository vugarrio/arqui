package es.ugarrio.arqui.billing.infrastructure.pdf;

import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.InvoiceNumber;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import es.ugarrio.arqui.billing.domain.model.TaxLine;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Smoke del render (design.md §10.6): bytes de PDF válidos y texto extraíble con el
 * número, el emisor, el descuento y el total. No se valida maquetación — el PDF es
 * proyección determinista de datos (I-6), lo que importa es que los datos estén.
 */
class OpenPdfInvoicePdfRendererTest {

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    @Test
    void generaPdfValidoConNumeroEmisorDescuentoYTotal() throws Exception {
        var invoice = Invoice.issue(
                InvoiceId.generate(), new InvoiceNumber("F2026", 123),
                UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-07-12T10:15:35Z"), Instant.parse("2026-07-12T10:15:30Z"),
                eur("108.90"), eur("18.90"),
                List.of(new InvoiceLine(UUID.randomUUID(), "KB-MECH-001", "Teclado mecánico", 1, eur("100.00"))),
                List.of(new TaxLine(new BigDecimal("21"), eur("90.00"), eur("18.90"))),
                new DiscountSnapshot("VERANO10", DiscountSnapshot.Type.PERCENT,
                        new BigDecimal("10"), eur("12.10")),
                new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123, Madrid"));

        byte[] pdf = new OpenPdfInvoicePdfRenderer().render(invoice);

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        String text = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
        assertThat(text).contains("F2026-000123");
        assertThat(text).contains("Arqui Tienda Demo S.L.");
        assertThat(text).contains("B00000000");
        assertThat(text).contains("KB-MECH-001");
        assertThat(text).contains("VERANO10");
        assertThat(text).contains("108.90");
    }

    @Test
    void esDeterminista_mismosDatosMismoContenidoExtraible() throws Exception {
        var invoice = Invoice.issue(
                InvoiceId.generate(), new InvoiceNumber("F2026", 7),
                UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-07-12T10:15:35Z"), Instant.parse("2026-07-12T10:15:30Z"),
                eur("121.00"), eur("21.00"),
                List.of(new InvoiceLine(UUID.randomUUID(), "SKU-1", "Producto", 1, eur("100.00"))),
                List.of(new TaxLine(new BigDecimal("21"), eur("100.00"), eur("21.00"))),
                null,
                new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123, Madrid"));

        var renderer = new OpenPdfInvoicePdfRenderer();
        String first = new PdfTextExtractor(new PdfReader(renderer.render(invoice))).getTextFromPage(1);
        String second = new PdfTextExtractor(new PdfReader(renderer.render(invoice))).getTextFromPage(1);

        // I-6: regenerable — el binario puede variar (metadatos), el contenido no
        assertThat(first).isEqualTo(second);
    }
}

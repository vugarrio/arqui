package es.ugarrio.arqui.billing.infrastructure.pdf;

import es.ugarrio.arqui.billing.application.port.out.InvoicePdfRenderer;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.TaxLine;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Adapter del port InvoicePdfRenderer con OpenPDF (design.md D-5; iText descartado por
 * AGPL). Plantilla programática simple: cabecera del emisor, número y fechas, tabla de
 * líneas, descuento si existe, desglose de IVA y total. Render BAJO DEMANDA en cada
 * descarga (I-6): los datos son inmutables → el resultado es determinista; no se
 * persiste binario jamás.
 */
@Component
public class OpenPdfInvoicePdfRenderer implements InvoicePdfRenderer {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Madrid"));

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
    private static final Font SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 10);
    private static final Font TABLE_HEADER = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);

    @Override
    public byte[] render(Invoice invoice) {
        var out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 40, 40, 50, 40);
        PdfWriter.getInstance(document, out);
        document.open();

        document.add(new Paragraph("FACTURA SIMPLIFICADA " + invoice.number().formatted(), TITLE));
        document.add(new Paragraph(" "));

        document.add(new Paragraph(invoice.seller().legalName(), SECTION));
        document.add(new Paragraph("NIF: " + invoice.seller().taxId(), BODY));
        document.add(new Paragraph(invoice.seller().address(), BODY));
        document.add(new Paragraph(" "));

        document.add(new Paragraph("Fecha de emisión: " + DATE_FORMAT.format(invoice.issuedAt()), BODY));
        document.add(new Paragraph("Fecha de pago: " + DATE_FORMAT.format(invoice.paidAt()), BODY));
        document.add(new Paragraph("Pedido: " + invoice.orderId(), BODY));
        document.add(new Paragraph(" "));

        document.add(linesTable(invoice));
        document.add(new Paragraph(" "));

        invoice.discount().ifPresent(discount -> {
            document.add(new Paragraph("Descuento aplicado (cupón %s): -%s %s".formatted(
                    discount.code(), discount.amount().amount(), discount.amount().currency()), BODY));
            document.add(new Paragraph(" "));
        });

        document.add(new Paragraph("Desglose de IVA", SECTION));
        document.add(taxTable(invoice));
        document.add(new Paragraph(" "));

        var total = new Paragraph("TOTAL: %s %s (IVA incluido: %s %s)".formatted(
                invoice.total().amount(), invoice.total().currency(),
                invoice.taxTotal().amount(), invoice.taxTotal().currency()), SECTION);
        total.setAlignment(Element.ALIGN_RIGHT);
        document.add(total);

        document.close();
        return out.toByteArray();
    }

    private static PdfPTable linesTable(Invoice invoice) {
        PdfPTable table = new PdfPTable(new float[]{2.2f, 5f, 1.3f, 2f});
        table.setWidthPercentage(100);
        header(table, "SKU", "Producto", "Cant.", "Precio ud.");
        for (InvoiceLine line : invoice.lines()) {
            cell(table, line.sku());
            cell(table, line.name());
            cell(table, String.valueOf(line.quantity()));
            cell(table, line.unitPrice().amount() + " " + line.unitPrice().currency());
        }
        return table;
    }

    private static PdfPTable taxTable(Invoice invoice) {
        PdfPTable table = new PdfPTable(new float[]{2f, 3f, 3f});
        table.setWidthPercentage(60);
        table.setHorizontalAlignment(Element.ALIGN_LEFT);
        header(table, "Tipo", "Base", "Cuota");
        for (TaxLine tax : invoice.taxBreakdown()) {
            cell(table, tax.ratePct() + " %");
            cell(table, tax.base().amount() + " " + tax.base().currency());
            cell(table, tax.tax().amount() + " " + tax.tax().currency());
        }
        return table;
    }

    private static void header(PdfPTable table, String... titles) {
        for (String title : titles) {
            PdfPCell cell = new PdfPCell(new Paragraph(title, TABLE_HEADER));
            cell.setPaddingBottom(6);
            table.addCell(cell);
        }
    }

    private static void cell(PdfPTable table, String text) {
        PdfPCell cell = new PdfPCell(new Paragraph(text, BODY));
        cell.setPaddingBottom(4);
        table.addCell(cell);
    }
}

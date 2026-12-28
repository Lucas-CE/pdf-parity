package demo;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPRow;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.draw.VerticalPositionMark;

/** Writes invoices with OpenPDF, with the layout rules measured on the PDFs that iText 7.2.6 produced. */
public class InvoicePdf {
    private static final Color HEAD = new Color(31, 78, 121), BAND = new Color(238, 242, 247);
    private static final float SIDE = 42, TOP = 48, BOTTOM = 54;
    /** Bottom margin for OpenPDF, a bit lower so rounding never moves a row. The page ends are decided in fitToPages. */
    private static final float LOOSE_BOTTOM = BOTTOM - 0.5f;
    private static final float BORDER = 0.5f;
    /** Default space above and below a paragraph, and default cell padding, in the original PDFs. */
    private static final float PARAGRAPH_GAP = 4, PADDING = 2;
    /** Extra word spacing over extra letter spacing in justified lines. */
    private static final float JUSTIFY_RATIO = 3;
    /** The original tables have half of the outer border inside the page margins. */
    private static final float TABLE_WIDTH = PageSize.A4.getWidth() - 2 * SIDE - BORDER;
    private static final int OPEN_TOP = Rectangle.LEFT | Rectangle.RIGHT | Rectangle.BOTTOM;

    static String money(long cents) { return String.format(Locale.US, "%,.2f", cents / 100.0); }

    public static void write(Invoice in, Path file) throws IOException {
        BaseFont regular = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        BaseFont bold = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        Font normal = new Font(regular, 10), strong = new Font(bold, 10), small = new Font(regular, 9);
        try (OutputStream out = Files.newOutputStream(file)) {
            Document doc = new Document(PageSize.A4, SIDE, SIDE, TOP, LOOSE_BOTTOM);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.open();
            addParagraph(doc, writer, "Invoice " + in.number(), new Font(bold, 20, Font.NORMAL, HEAD), PARAGRAPH_GAP, Element.ALIGN_LEFT);

            PdfPTable top = new PdfPTable(new float[]{3, 2});
            top.setWidthPercentage(100);
            top.setSpacingAfter(14 + BORDER / 2);
            Phrase billTo = new Phrase("Bill to\n", strong);
            billTo.add(new Chunk(in.customer() + "\n" + in.address(), normal));
            top.addCell(cell(billTo, normal, PADDING, PADDING, Element.ALIGN_LEFT, Rectangle.NO_BORDER));
            top.addCell(cell(new Phrase("Date: " + in.date() + "\nDue: " + in.due(), normal), normal, PADDING, PADDING, Element.ALIGN_RIGHT, Rectangle.NO_BORDER));
            doc.add(top);

            PdfPTable t = new PdfPTable(new float[]{12, 48, 10, 14, 16});
            t.setTotalWidth(TABLE_WIDTH);
            t.setLockedWidth(true);
            t.setHeaderRows(1);
            Font white = new Font(bold, 10, Font.NORMAL, Color.WHITE);
            for (String h : new String[]{"Code", "Description", "Qty", "Price", "Amount"}) {
                PdfPCell c = tableCell(h, white, 5, Element.ALIGN_LEFT, Color.BLACK);
                c.setBorder(Rectangle.BOX);
                c.setBackgroundColor(HEAD);
                t.addCell(c);
            }
            long total = 0;
            int row = 0;
            for (Invoice.Item it : in.items()) {
                long amount = it.cents() * it.quantity();
                total += amount;
                String[] v = {it.code(), it.description(), String.valueOf(it.quantity()), money(it.cents()), money(amount)};
                for (int i = 0; i < v.length; i++) {
                    PdfPCell c = tableCell(v[i], small, PADDING, i > 1 ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT, Color.LIGHT_GRAY);
                    if (row % 2 == 1) c.setBackgroundColor(BAND);
                    t.addCell(c);
                }
                row++;
            }
            PdfPCell label = tableCell("Total", strong, PADDING, Element.ALIGN_RIGHT, Color.BLACK);
            label.setColspan(4);
            t.addCell(label);
            t.addCell(tableCell(money(total), strong, PADDING, Element.ALIGN_RIGHT, Color.BLACK));
            // the margins set here apply from the next page: there the outer border also starts inside the margin
            doc.setMargins(SIDE, SIDE, TOP + BORDER / 2, LOOSE_BOTTOM);
            fitToPages(t, writer.getVerticalPosition(true), PageSize.A4.getHeight() - TOP - BORDER / 2, BORDER / 2);
            t.setSpacingAfter(BORDER / 2);
            doc.add(t);
            doc.setMargins(SIDE, SIDE, TOP, LOOSE_BOTTOM);

            addParagraph(doc, writer, "Notes", new Font(bold, 12), 16, Element.ALIGN_LEFT);
            addParagraph(doc, writer, in.notes(), normal, PARAGRAPH_GAP, Element.ALIGN_JUSTIFIED);
            addParagraph(doc, writer, "Payment within 30 days. Please quote the invoice number.", normal, PARAGRAPH_GAP, Element.ALIGN_LEFT);
            doc.close();
        }
    }

    /** Ascent of the font (or descent, which is negative) as the original layout used it. */
    private static float metric(Font font, int key) {
        return 1.2f * font.getBaseFont().getFontDescriptor(key, 1000) * font.getSize() / 1000;
    }

    private static float textHeight(Font font) { return metric(font, BaseFont.ASCENT) - metric(font, BaseFont.DESCENT); }

    /** Distance between two lines. */
    private static float leading(Font font) { return 1.35f * textHeight(font); }

    /** Baseline of a line, measured from the top of the line. */
    private static float baseline(Font font) {
        return (leading(font) + metric(font, BaseFont.ASCENT) + metric(font, BaseFont.DESCENT)) / 2;
    }

    /** Empty space below the text of a line. The original ignores it when it checks if the last line fits on the page. */
    private static float squeeze(Font font) { return (leading(font) - textHeight(font)) / 2; }

    /** A cell with its text at the same height as in the original. The font sets the line height. */
    private static PdfPCell cell(Phrase text, Font font, float horizontal, float vertical, int alignment, int border) {
        float leading = leading(font), below = leading - baseline(font);
        PdfPCell c = new PdfPCell(text);
        c.setLeading(leading, 0);
        c.setHorizontalAlignment(alignment);
        c.setSpaceCharRatio(JUSTIFY_RATIO);
        c.setBorder(border);
        c.setPaddingLeft(horizontal);
        c.setPaddingRight(horizontal);
        // OpenPDF puts the first baseline one leading below the padding
        c.setPaddingTop(vertical - below);
        c.setPaddingBottom(vertical + below);
        return c;
    }

    /** The top border is left to the row above, whose colour is the one seen in the original. */
    private static PdfPCell tableCell(String text, Font font, float padding, int alignment, Color border) {
        PdfPCell c = cell(new Phrase(text, font), font, padding + BORDER / 2, padding + BORDER / 2, alignment, OPEN_TOP);
        c.setBorderWidth(BORDER);
        c.setBorderColor(border);
        return c;
    }

    /** Adds a paragraph as a table with one cell, so page breaks follow the same rule as in the tables. */
    private static void addParagraph(Document doc, PdfWriter writer, String text, Font font, float gapAbove, int alignment) {
        Phrase phrase = new Phrase(text, font);
        // glue at the end keeps the last line of a justified paragraph from being stretched
        if (alignment == Element.ALIGN_JUSTIFIED) phrase.add(new Chunk(new VerticalPositionMark()));
        PdfPCell c = cell(phrase, font, 0, PARAGRAPH_GAP, alignment, Rectangle.NO_BORDER);
        c.setPaddingTop(c.getPaddingTop() + gapAbove - PARAGRAPH_GAP);
        PdfPTable t = new PdfPTable(1);
        t.setTotalWidth(PageSize.A4.getWidth() - 2 * SIDE);
        t.setLockedWidth(true);
        t.addCell(c);
        fitToPages(t, writer.getVerticalPosition(true), PageSize.A4.getHeight() - TOP, 0);
        doc.add(t);
    }

    /**
     * Splits the rows that cross the end of a page, as the original did: as many lines as fit stay, and the row ends right below them.
     * The last row of a page may go over the bottom margin by the empty space under its text; it is drawn only down to the margin.
     */
    private static void fitToPages(PdfPTable table, float y, float pageTop, float halfBorder) {
        float limit = BOTTOM + halfBorder;
        y -= table.getHeaderHeight();
        for (int k = table.getHeaderRows(); k < table.size(); k++) {
            PdfPRow row = table.getRow(k);
            PdfPCell text = Arrays.stream(row.getCells()).filter(c -> c != null && c.getPhrase() != null).findFirst().orElseThrow();
            float line = text.getLeading(), oneLine = text.getPaddingTop() + line + text.getPaddingBottom();
            float squeeze = squeeze(text.getPhrase().getFont()), lowest = limit - squeeze;
            float full = table.getRowHeight(k), height = full;
            while (y - height < lowest && height > oneLine + 0.1f) height -= line;
            if (y - height < lowest) { // not even one line fits
                y = pageTop - table.getHeaderHeight();
                k--;
                continue;
            }
            float excess = Math.max(0, limit - (y - height));
            // measured: a split row that keeps two lines or more also ends without the empty space under its last line
            if (height < full && height > oneLine + 0.1f) excess = Math.max(excess, squeeze);
            if (excess > 0)
                for (PdfPCell c : row.getCells()) if (c != null) c.setPaddingBottom(c.getPaddingBottom() - excess);
            if (height < full) {
                PdfPRow rest = row.splitRow(table, k, height - excess + 0.01f);
                for (PdfPCell c : rest.getCells()) if (c != null) c.setPaddingBottom(c.getPaddingBottom() + excess);
                rest.calculateHeights();
                table.getRows().add(k + 1, rest);
                y = pageTop - table.getHeaderHeight();
            } else {
                row.calculateHeights();
                y -= height;
            }
        }
    }

    /** Usage: InvoicePdf output-folder seed [seed...] */
    public static void main(String[] args) throws IOException {
        Path out = Files.createDirectories(Path.of(args[0]));
        for (int i = 1; i < args.length; i++) write(Invoice.of(Long.parseLong(args[i])), out.resolve("invoice-" + args[i] + ".pdf"));
    }
}

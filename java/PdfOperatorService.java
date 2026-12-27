// Derived from database-export (https://github.com/PomZWJ/database-export), commit c92095a.
// Copyright (c) 2021 PomZWJ. MIT License, full text in THIRD_PARTY_NOTICES.md.
// Changed by Lucas Carrasco in 2026: writes the PDF with OpenPDF 3.0.8 instead of iText 7.2.6.
// Needs the rest of database-export to compile. Comments translated from Chinese.
package io.github.pomzwj.dbexport.core.filegeneration.pdf;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import io.github.pomzwj.dbexport.core.anno.DataColumnName;
import io.github.pomzwj.dbexport.core.anno.DbIndexName;
import io.github.pomzwj.dbexport.core.constant.DataBaseConfigConstant;
import io.github.pomzwj.dbexport.core.domain.*;
import io.github.pomzwj.dbexport.core.filegeneration.AbstractFileGenerationService;
import io.github.pomzwj.dbexport.core.utils.ClassUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Exports a PDF with OpenPDF: one table of columns and one of indexes for each database table.
 *
 * @author PomZWJ
 */
public class PdfOperatorService extends AbstractFileGenerationService {
    static final Logger log = LoggerFactory.getLogger(PdfOperatorService.class);
    // table header colour
    static final Color headerCustomColor = new Color(68, 114, 196);
    private static final float MARGIN = 36;
    private static final float BORDER = 0.5f;
    private static final float PADDING = 2;
    private static final float TITLE_SIZE = 15;
    private static final float BODY_SIZE = 8;
    private static final BaseFont font;
    static {
        try {
            String charPath = DataBaseConfigConstant.SYSTEM_FILE_DIR + File.separator + DataBaseConfigConstant.CALLIGRAPHIC_TEMPLATE;
            font = BaseFont.createFont(charPath + ",0", BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        } catch (IOException | org.openpdf.text.DocumentException e) {
            throw new RuntimeException(e);
        }
    }

    private PdfOperatorService() {

    }

    private static volatile PdfOperatorService instance;

    /**
     * Returns the single instance (double-checked locking).
     *
     * @return the single instance
     */
    public static PdfOperatorService getInstance() {
        if (instance == null)
            synchronized (PdfOperatorService.class) {
                if (instance == null)
                    instance = new PdfOperatorService();
            }
        return instance;
    }

    /**
     * Writes the tables to the PDF file.
     *
     * @param tableList  tables to write
     * @param targetFile destination file
     * @throws Exception if the file cannot be written
     */
    @Override
    protected void makeFileStream(List<DbTable> tableList, File targetFile) throws Exception {
        DbExportConfig dbExportConfig = dbExportConfigThreadLocal.get();
        DbBaseInfo dbBaseInfo = dbBaseInfoThreadLocal.get();
        boolean searchIndex = dbExportConfig.isSearchIndex();
        Class<? extends DbColumnInfo> columnInfoClazz = dbExportConfig.getDbColumnInfoDynamicClazz();
        Class<? extends DbIndexInfo> indexInfoClazz = dbExportConfig.getDbIndexInfoDynamicClazz();
        List<Field> columnFields = ClassUtils.sortColumnField(columnInfoClazz);
        List<Field> indexFields = ClassUtils.sortIndexField(indexInfoClazz);
        List<String> columnHeaders = new ArrayList<>(columnFields.size());
        for (Field field : columnFields) {
            columnHeaders.add(field.getAnnotation(DataColumnName.class).name());
        }
        List<String> indexHeaders = new ArrayList<>(indexFields.size());
        for (Field field : indexFields) {
            indexHeaders.add(field.getAnnotation(DbIndexName.class).name());
        }
        Document document = new Document(PageSize.A4, MARGIN, MARGIN, MARGIN, MARGIN - squeeze(BODY_SIZE) + BORDER / 2);
        try (FileOutputStream out = new FileOutputStream(targetFile)) {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();
            for (int i = 0; i < tableList.size(); i++) {
                DbTable dbTable = tableList.get(i);
                document.add(createTitle((i + 1) + "." + dbTable.getTableName() + "(" + dbTable.getTableComments() + ")"));
                addTable(document, writer, createTable(columnHeaders, this.getTableColumnData(dbTable, columnInfoClazz)));
                if (searchIndex) {
                    document.add(createTitle("索引信息"));
                    addTable(document, writer, createTable(indexHeaders, this.getTableIndexData(dbTable, indexInfoClazz)));
                }
            }
            document.close();
        }
    }

    /** Adjustment 1, line height. Ascent or descent of the font, scaled to fit the measured output. */
    private static float metric(int key, float size) {
        return 1.2f * (int) font.getFontDescriptor(key, 1000) * size / 1000;
    }

    /** Adjustment 1. Line height that reproduces the original PDFs: 1.35 x (ascent - descent). */
    private static float leading(float size) {
        return 1.35f * (metric(BaseFont.ASCENT, size) - metric(BaseFont.DESCENT, size));
    }

    /** Adjustment 1. Baseline of the first line, measured from the top of the line. */
    private static float baseline(float size) {
        return leading(size) / 2 + (metric(BaseFont.ASCENT, size) + metric(BaseFont.DESCENT, size)) / 2;
    }

    /** Adjustment 3, bottom of the page. The last line only needs its text to fit, not the empty space below it. */
    private static float squeeze(float size) {
        return (leading(size) - (metric(BaseFont.ASCENT, size) - metric(BaseFont.DESCENT, size))) / 2;
    }

    /** Moves the whole table to a new page when the header and first row do not fit. No verdict changed without this rule. */
    private static void addTable(Document document, PdfWriter writer, PdfPTable table) {
        // half of the outer border falls outside the content area, as in the original PDFs
        table.setTotalWidth(PageSize.A4.getWidth() - 2 * MARGIN - BORDER);
        table.setLockedWidth(true);
        float needed = table.getRowHeight(0) + (table.size() > 1 ? Math.min(table.getRowHeight(1), leading(BODY_SIZE) + 2 * PADDING + BORDER) : 0);
        if (writer.getVerticalPosition(true) - needed < document.bottomMargin()) {
            document.newPage();
        }
        document.add(table);
    }

    private static PdfPTable createTitle(String text) {
        PdfPCell cell = createCell(text, new Font(font, TITLE_SIZE, Font.BOLD), 0, 4 + BORDER / 2);
        float spare = squeeze(TITLE_SIZE) - squeeze(BODY_SIZE);
        cell.setPaddingBottom(cell.getPaddingBottom() - spare);
        cell.setBorder(Rectangle.NO_BORDER);
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        table.addCell(cell);
        table.setSpacingAfter(spare);
        return table;
    }

    private static PdfPTable createTable(List<String> headers, List<List<String>> rows) throws org.openpdf.text.DocumentException {
        PdfPTable table = new PdfPTable(headers.size());
        table.setWidthPercentage(100);
        table.setWidths(columnWidths(headers, rows, PageSize.A4.getWidth() - 2 * MARGIN - BORDER));
        table.setHeaderRows(1);
        table.setSplitLate(false);
        Font headerFont = new Font(font, BODY_SIZE, Font.NORMAL, Color.WHITE);
        for (String header : headers) {
            PdfPCell cell = createCell(header, headerFont, PADDING + BORDER / 2, PADDING + BORDER / 2);
            cell.setBackgroundColor(headerCustomColor);
            table.addCell(cell);
        }
        Font bodyFont = new Font(font, BODY_SIZE);
        for (List<String> row : rows) {
            for (String value : row) {
                table.addCell(createCell(value == null ? "" : value, bodyFont, PADDING + BORDER / 2, PADDING + BORDER / 2));
            }
        }
        return table;
    }

    private static PdfPCell createCell(String text, Font textFont, float horizontal, float vertical) {
        float size = textFont.getSize();
        float height = leading(size);
        PdfPCell cell = new PdfPCell(new Phrase(height, text.isEmpty() ? " " : text, textFont));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell.setBorderWidth(BORDER);
        cell.setPaddingLeft(horizontal);
        // slack for rounding, so a word of exactly the same width is not split
        cell.setPaddingRight(Math.max(0, horizontal - 0.01f));
        cell.setLeading(height, 0);
        // OpenPDF puts the first baseline one leading down; move it up to where it was in the original PDFs
        cell.setPaddingTop(vertical + baseline(size) - height);
        cell.setPaddingBottom(vertical + height - baseline(size));
        return cell;
    }

    /** Adjustment 2, column widths. If everything fits, scale the maximum widths; if not, share the space between minimum and maximum. */
    static float[] columnWidths(List<String> headers, List<List<String>> rows, float available) {
        int columns = headers.size();
        float[] min = new float[columns];
        float[] max = new float[columns];
        measure(headers, min, max);
        for (List<String> row : rows) {
            measure(row, min, max);
        }
        float sumMin = 0;
        float sumMax = 0;
        for (int i = 0; i < columns; i++) {
            min[i] += 2 * PADDING + BORDER;
            max[i] += 2 * PADDING + BORDER;
            sumMin += min[i];
            sumMax += max[i];
        }
        float[] widths = new float[columns];
        for (int i = 0; i < columns; i++) {
            if (sumMax <= available) {
                widths[i] = max[i] * available / sumMax;
            } else if (sumMin < available) {
                widths[i] = min[i] + (max[i] - min[i]) * (available - sumMin) / (sumMax - sumMin);
            } else {
                widths[i] = min[i];
            }
        }
        return widths;
    }

    private static void measure(List<String> values, float[] min, float[] max) {
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i) == null ? "" : values.get(i);
            max[i] = Math.max(max[i], font.getWidthPoint(value, BODY_SIZE));
            StringBuilder word = new StringBuilder();
            for (char c : value.toCharArray()) {
                boolean blank = Character.isWhitespace(c);
                if (!blank) {
                    word.append(c);
                }
                // a line can only break after a space, a hyphen or a CJK character
                if (blank || c == '-' || c >= 0x2E80) {
                    min[i] = Math.max(min[i], font.getWidthPoint(word.toString(), BODY_SIZE));
                    word.setLength(0);
                }
            }
            min[i] = Math.max(min[i], font.getWidthPoint(word.toString(), BODY_SIZE));
        }
    }
}

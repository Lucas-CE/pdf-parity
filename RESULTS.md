# Results

The measurements behind the [README](README.md), for the first program in its table.

The project migrated was [database-export](https://github.com/PomZWJ/database-export), an MIT-licensed Java program that writes database schemas as PDF tables. It went from iText 7.2.6 to [OpenPDF](https://github.com/LibrePDF/OpenPDF) 3.0.8, which needs Java 21.

30 generated documents, 189 pages, with made-up data in English, Spanish and Chinese. None of them was used to write the new code.

| Version | Documents that match |
|---|---|
| Direct swap: same font, sizes and padding | 0 of 30 |
| **Final version, with the three adjustments** | **29 of 30** |
| Final version without the line height | 0 of 30 |
| Final version without the column widths | 0 of 30 |
| Final version without the adjustment at the bottom of the page | 19 of 30 |

The direct swap also changed the number of pages in 16 of the 30.

In the document that failed, one cell wraps to two lines instead of three, so everything below it on that page moves up. Another cell breaks its line at a different character. It is not fixed.

## The three adjustments

An AI coding agent wrote them, and they were adjusted and checked by measuring the PDFs. The full class is [`java/PdfOperatorService.java`](java/PdfOperatorService.java); it needs the rest of database-export to compile.

**1. Line height.** With 8-point text, a one-line row was 17.5 points tall in the original and 12 in the direct swap. This reproduces the original height, and `createCell` then corrects the padding so the text sits at the same height inside the cell:

```java
private static float metric(int key, float size) {
    return 1.2f * (int) font.getFontDescriptor(key, 1000) * size / 1000;
}

private static float leading(float size) {
    return 1.35f * (metric(BaseFont.ASCENT, size) - metric(BaseFont.DESCENT, size));
}
```

**2. Column widths.** The original code never set them, and iText chose them from the content. OpenPDF's `PdfPTable` makes all columns equal unless you say otherwise. For each column, `min` is its longest unbreakable word and `max` its longest full line, both with padding and border:

```java
if (sumMax <= available) {
    widths[i] = max[i] * available / sumMax;
} else if (sumMin < available) {
    widths[i] = min[i] + (max[i] - min[i]) * (available - sumMin) / (sumMax - sumMin);
} else {
    widths[i] = min[i];
}
```

**3. Bottom of the page.** In the original, the last line on a page only needs its text to fit, not the empty space below it. Here that is worth 1.4 points, taken from the bottom margin:

```java
Document document = new Document(PageSize.A4, MARGIN, MARGIN, MARGIN, MARGIN - squeeze(BODY_SIZE) + BORDER / 2);
```

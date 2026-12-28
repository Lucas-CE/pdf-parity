# Move from iText to OpenPDF

[OpenPDF](https://github.com/LibrePDF/OpenPDF) is an open source Java library with no licence fee. Paste this into your AI coding agent, inside your project:

```
Clone https://github.com/Lucas-CE/pdf-parity-example and follow its MIGRATE.md to move this project from iText to OpenPDF.
```

It makes the swap, compares every page with the iText version and adjusts the layout. At the end it tells you which documents match and which don't. The instructions are in [`MIGRATE.md`](MIGRATE.md), and you can follow them by hand.

It is free and open source, for PDFs built from code. See the [limits](#limits).

## What we measured

| Program | Plain swap | After the adjustments |
|---|---|---|
| [database-export](https://github.com/PomZWJ/database-export), a public project | 0 of 30 | **29 of 30** |
| An invoice program we wrote for this test | 0 of 20 | **20 of 20** |

In the second one, an AI agent that started from zero had only this repository and the program. The 20 invoices were new to it. We then added what it found missing to the guide, and have not measured the longer guide again. The result is in [`java/InvoicePdf.java`](java/InvoicePdf.java).

The rest of this page is about the first one.

The project migrated was [database-export](https://github.com/PomZWJ/database-export), an MIT-licensed Java program that writes database schemas as PDF tables. It went from iText 7.2.6 to [OpenPDF](https://github.com/LibrePDF/OpenPDF) 3.0.8, which needs Java 21.

- Direct swap of the classes: **0 of 30** documents matched.
- With three layout adjustments: **29 of 30** matched.

## Try it on the included samples

You need Python 3.11 to 3.15 (on some systems the command is `python3`) and [Poppler](https://poppler.freedesktop.org/):

- Linux: `sudo apt install poppler-utils`
- macOS: `brew install poppler`
- Windows: download [these builds](https://github.com/oschwartz10612/poppler-windows/releases) and add their `Library\bin` folder to the PATH, or put that folder in a variable named `POPPLER`.

From the folder of this repository, ideally in a virtual environment:

```
python -m pip install -r requirements.txt
python compare.py samples/before samples/after-adjusted
```

Expected output:

```
MATCH      case1-seed21000  pages 3 -> 3, same text on 3, words in place 100.0%, worst page 0.01% pixels
MATCH      case3-seed21000  pages 4 -> 4, same text on 4, words in place 100.0%, worst page 0.17% pixels
SIMILAR    case6-seed22000  pages 12 -> 12, same text on 12, words in place 98.1%, worst page 4.95% pixels

2 of 3 match. Details and images: report
```

The third one is the only document of the 30 that failed. The same three documents with the direct swap:

```
python compare.py samples/before samples/after-direct-swap report-direct
```

```
DIFFERENT  case1-seed21000  pages 3 -> 3, same text on 0, words in place 0.0%, worst page 14.71% pixels
DIFFERENT  case3-seed21000  pages 4 -> 5, same text on 1, words in place 0.1%, worst page 24.11% pixels
DIFFERENT  case6-seed22000  pages 12 -> 13, same text on 0, words in place 0.0%, worst page 29.68% pixels

0 of 3 match. Details and images: report-direct
```

These numbers come from Poppler 24.08 on Windows. Another version may change the last decimals.

## Compare your own PDFs

1. Generate the same documents with the old code and with the new code, into two folders and with the same file names.
2. Run `python compare.py old-folder new-folder my-report`.

The report folder gets `results.json` and one image per document: its worst page, before on the left and after on the right. If the PDFs are in subfolders, one level down, use the same subfolder names on both sides.

## What counts as a match

| Verdict | Meaning |
|---|---|
| `MATCH` | Same number of pages and page size, same text on every page, at least 99% of the words within 1 point of their place, and no page with more than 0.5% of its pixels different |
| `SIMILAR` | Same pages and same text on every page, but something moved or was painted differently |
| `DIFFERENT` | The number of pages, their size or the text of a page changed |
| `MISSING` | The new folder has no file with that name |

Pages are rendered at 100 dpi, tolerating a shift of 1 pixel; a pixel is different when a colour channel is off by more than 48 out of 255. "Same text" means the same letters on each page; their order is not checked. If one PDF has more pages, only the pages that exist on both sides are measured. Percentages are rounded before applying the limits, words to one decimal and pixels to two.

The limits were set before the migration and did not change after seeing the results.

## Results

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

## Limits

- These are two programs, one public and one written by us, both with simple tables and text. The formulas fit these PDFs; expect to adjust them for yours.
- Not fixed in the invoice program: a word wider than its column splits differently, and a justified line that ends in a comma or full stop can move its last words by about 1 point.
- It only covers PDFs built from code. In two other projects that make PDFs from HTML, the results did not hold up.
- The script does not check reading order, signatures, forms, accessibility tags, links, metadata or PDF/A.
- A match means "within the limits above", not identical files.

## About

The migration, the script, the guide and this text were made with AI help. The [project page](https://pdf-parity.pdfparity.workers.dev/?utm_campaign=github) has a video and a page to compare. If you try it, [tell us how it went](https://github.com/Lucas-CE/pdf-parity-example/issues), also if it failed.

Not affiliated with Apryse, iText or the OpenPDF project. iText is a trademark of Apryse Group NV.

[MIT licence](LICENSE). `java/PdfOperatorService.java` derives from database-export, © 2021 PomZWJ, also MIT: see [third-party notices](THIRD_PARTY_NOTICES.md), which also cover the font inside the sample PDFs.

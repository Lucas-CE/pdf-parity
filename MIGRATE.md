# Move a Java project from iText to OpenPDF

Instructions for an AI coding agent. A person can follow them too.

The goal: the project builds its PDFs with [OpenPDF](https://github.com/LibrePDF/OpenPDF) instead of iText, and `compare.py` in this repository shows which documents still look the same. Swapping the classes is not enough: in the two programs we measured, a plain swap matched 0 of 30 and 0 of 20 documents, and the adjusted versions 29 of 30 and 20 of 20.

## Before you start

Stop and tell the user if any of these apply, because this guide has not been shown to work there:

- The PDFs are made from HTML (`html2pdf`, `HtmlConverter`, `XMLWorker`).
- They need signatures, fillable forms, PDF/A or accessibility tags.
- The project is .NET.

Rules:

- Work on a branch or a copy. Do not remove iText until the comparison is done.
- Do not read or decompile iText's source code. Learn its behaviour by measuring the PDFs it produces.
- Use made-up data. Do not send real documents anywhere.
- Do not change the limits in `compare.py` to get a match.

## 1. Pick the OpenPDF version

| Java in the project | OpenPDF | Package |
|---|---|---|
| 25 or later | 4.0 | `org.openpdf` |
| 21 | 3.0 | `org.openpdf` |
| 17 | 2.0 | `com.lowagie` |
| 11 | 1.4 | `com.lowagie` |
| 8 | 1.3 | `com.lowagie` |

Check the [current table](https://github.com/LibrePDF/OpenPDF#supported-java-versions). Our results were measured with 3.0.8 only. The Maven artifact is `com.github.librepdf:openpdf`.

## 2. Save the PDFs from before

1. Find every place that builds a PDF and list the kinds of document.
2. Write a small generator that calls the existing iText code with made-up data and a fixed seed, and writes one PDF per document into `before/`.
3. Cover what breaks layouts: one page and many pages, rows that wrap, words wider than their column, empty cells, and every language the project prints. If the project's own test data never produces a case, write that input by hand.
4. For each kind of block (table row, paragraph, heading), include documents where it falls right at the end of a page. Change the number of rows one by one until you have them.
5. Make at least 8 documents for tuning. Make 10 or more others with different seeds in `before-held-out/`, and do not look at them until step 5.

## 3. Swap the classes

Write the plain OpenPDF version, generate the tuning documents into `after/`, and run:

```
python compare.py before after report
```

Write down how many match. This is the number to improve.

| iText 7 or later | OpenPDF |
|---|---|
| `PdfDocument` + `PdfWriter` + `Document` | `Document` + `PdfWriter.getInstance(document, out)`, then `document.open()` |
| `Paragraph`, `Text` | `Paragraph`, `Phrase`, `Chunk` |
| `Table`, `Cell` | `PdfPTable`, `PdfPCell` |
| `addHeaderCell` | add those cells first, then `setHeaderRows(n)` |
| `new Cell(rows, columns)` | `setRowspan`, `setColspan` |
| `UnitValue.createPercentArray`, `setWidth` | `setWidths`, `setWidthPercentage` |
| A table inside a cell | `new PdfPCell(innerTable)` |
| `setMarginTop`, `setMarginBottom` | `setSpacingBefore`, `setSpacingAfter` |
| `LineSeparator` | `LineSeparator`, in the `pdf.draw` package |
| `PdfFontFactory.createFont` | `BaseFont.createFont` + `Font` |
| `AreaBreak` | `document.newPage()` |
| `PdfCanvas` | `PdfContentByte` |
| Page event handler | `PdfPageEventHelper` |

The names on the right were checked in OpenPDF 3.0.8. Nested tables and line separators were in neither of the programs we measured, so expect to work out their spacing yourself.

## 4. Adjust until they match

Look at the first difference on the first page that fails, fix that rule, and run the comparison again. Position errors add up down the page, so later differences often disappear on their own. To get exact numbers, run `python dump.py before/x.pdf 1` (it needs `pypdf`) and the same for `after/x.pdf`: it prints the drawing commands of a page, with the position of every line, border and colour.

There are two finished examples to copy ideas from: [`java/InvoicePdf.java`](java/InvoicePdf.java), an invoice with fixed column widths, paragraphs and rows that split across pages, and [`java/PdfOperatorService.java`](java/PdfOperatorService.java), a report whose column widths depend on the content.

Check these in order. The numbers come from PDFs made with iText 7.2.6 and its default settings; measure yours.

1. **Line height.** OpenPDF uses a fixed leading; iText takes it from the font. The formula that fitted both programs is `leading` in the examples, and `baseline` places the text inside the line.
2. **Default spaces.** iText left 4 points above and 4 below each paragraph, and they add up. Table cells had 2 points of padding.
3. **Tables.** Half of the outer border sits inside the margins, so a table with 0.5-point borders is 0.5 points narrower than the text area and starts 0.25 lower. Where two cells share a border, the colour of the row above wins.
4. **Column widths.** If the original code sets no widths, iText chooses them from the content, and OpenPDF makes the columns equal. Compute them as `PdfOperatorService.java` does.
5. **Bottom of the page.** In iText the last line only needs its text to fit, not the empty space below it. That is worth 1 to 2.5 points, depending on the font size. With one font size, lowering the bottom margin is enough. With several, decide the page ends yourself, as `fitToPages` does in `InvoicePdf.java`. In OpenPDF, new margins apply from the next page.
6. **Rows that split across pages.** Call `setSplitLate(false)` or split the rows yourself. OpenPDF stretches the first half of a split row down to the margin; iText ends it below its last line.
7. **Justified text.** Set the space-to-character ratio to 3 with `setSpaceCharRatio`, and make sure OpenPDF does not stretch the last line of the paragraph.

Fix rules, not documents: no conditions for one file and no offsets that only suit one page.

When every tuning document matches, look at the images too. The script can miss pale colours and a border that is one or two points off. Stop there, or when several attempts in a row improve nothing.

## 5. Check with documents you did not tune

Generate the held-out documents with the new code and compare them once. This is the number that counts. If you change the code after seeing it, make new held-out documents.

## 6. Tell the user

Report, without rounding up:

- How many held-out documents match, out of how many, next to the number for the plain swap.
- Which documents do not match and what is different, with the images from the report folder.
- What was not checked: reading order, links, metadata, accessibility, signatures and forms.
- That a match means "within the limits", not identical files.

Remove the iText dependency only after the user agrees. Leaving iText does not settle questions about past use. That is one for a lawyer.

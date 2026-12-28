# Move from iText to OpenPDF

[OpenPDF](https://github.com/LibrePDF/OpenPDF) is an open source Java library with no licence fee. Paste this into your AI coding agent, inside your project:

```
Clone https://github.com/Lucas-CE/pdf-parity-example and follow its MIGRATE.md to move this project from iText to OpenPDF.
```

It makes the swap, compares every page with the iText version and adjusts the layout. At the end it tells you which documents match and which don't.

![The same page made with iText, with OpenPDF after swapping the classes, and with OpenPDF after the adjustments](docs/before-after.png)

It is free and open source, for PDFs built from code. See the [limits](#limits).

## What we measured

| Program | Plain swap | After the adjustments |
|---|---|---|
| [database-export](https://github.com/PomZWJ/database-export), a public project | 0 of 30 | **29 of 30** |
| An invoice program we wrote for this test | 0 of 20 | **20 of 20** |

In the second one, an AI agent that started from zero had only this repository and the program. The 20 invoices were new to it. We then added what it found missing to the guide, and have not measured the longer guide again.

The details, and the one document that failed, are in [`RESULTS.md`](RESULTS.md).

## What is here

| File | What it is |
|---|---|
| [`MIGRATE.md`](MIGRATE.md) | The guide, for your agent or for you |
| [`compare.py`](compare.py) | Compares two folders of PDFs, page by page |
| [`dump.py`](dump.py) | Prints the drawing commands of a page, for exact positions |
| [`java/InvoicePdf.java`](java/InvoicePdf.java) | Finished example: an invoice with paragraphs and tables |
| [`java/PdfOperatorService.java`](java/PdfOperatorService.java) | Finished example: a report whose column widths depend on the content |

## Try the comparison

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

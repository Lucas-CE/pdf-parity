"""Compare two folders of PDFs, before and after a change of library.

usage: python compare.py BEFORE AFTER [REPORT]

Files are paired by name. The rules were fixed before the migration was written:

MATCH     = same pages and page size, same text on every page, 99% of the words within 1 pt
            of their place, and at most 0.5% of the pixels different on any page
            (at 100 dpi, tolerating a shift of 1 pixel).
SIMILAR   = same pages and same text on every page, but something moved or was painted differently.
DIFFERENT = the number of pages, their size or their text changed.
MISSING   = there is no file with that name in AFTER.
"""
import collections, json, os, pathlib, re, shutil, subprocess, sys, tempfile, unicodedata
import xml.etree.ElementTree as ET
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from PIL import Image, ImageFilter

MAX_SHIFT_PT, MIN_WORDS_PCT, MAX_PIXELS_PCT, DPI = 1, 99, .5, 100


def find_poppler():
    """Folder with Poppler's pdftotext and pdftoppm: the POPPLER variable, or else the PATH."""
    given = os.environ.get('POPPLER')
    for folder in [given] if given else os.environ.get('PATH', '').split(os.pathsep):
        tools = [shutil.which(os.path.join(folder, name)) for name in ('pdftotext', 'pdftoppm')]
        if not folder or not all(tools): continue
        # Xpdf ships tools with the same names (Git for Windows includes one) that lack the options used here
        about = subprocess.run([tools[0], '-v'], capture_output=True)
        if b'poppler' in (about.stdout + about.stderr).lower(): return os.path.abspath(folder)
    sys.exit('Poppler not found. Install it, or set the POPPLER variable to the folder that has pdftotext and pdftoppm.')


def tool(name):
    return os.path.join(os.environ['POPPLER'], name)


def words(pdf):
    x = subprocess.run([tool('pdftotext'), '-bbox', '-enc', 'UTF-8', str(pdf), '-'], capture_output=True, check=True).stdout.decode('utf8')
    x = re.sub(r'[\x00-\x08\x0b\x0c\x0e-\x1f]', '', x)
    pages = []
    for p in ET.fromstring(x).iter('{http://www.w3.org/1999/xhtml}page'):
        found = []
        for w in p:
            t = ''.join(unicodedata.normalize('NFKC', w.text or '').split())
            if not t: continue
            x0, y0, x1, y1 = (float(w.get(k)) for k in ('xMin', 'yMin', 'xMax', 'yMax'))
            found.append((t, x0, (y0+y1)/2, x1))
        pages.append((round(float(p.get('width'))), round(float(p.get('height'))), found))
    return pages


def images(pdf, folder):
    subprocess.run([tool('pdftoppm'), '-r', str(DPI), '-png', str(pdf), str(folder/'p')], check=True, capture_output=True)
    return [Image.open(f).convert('RGB') for f in sorted(folder.glob('p*.png'))]


def pixel_difference(a, b):
    if a.size != b.size: b = b.resize(a.size)
    def spread(i, f): return np.asarray(i.filter(f(3)), dtype=np.int16)
    A, B = np.asarray(a, dtype=np.int16), np.asarray(b, dtype=np.int16)
    # a pixel counts when it falls outside the range of its neighbours in the other image, checked both ways
    d = np.maximum(np.maximum(spread(b, ImageFilter.MinFilter)-A, A-spread(b, ImageFilter.MaxFilter)),
                   np.maximum(spread(a, ImageFilter.MinFilter)-B, B-spread(a, ImageFilter.MaxFilter))).max(axis=2)
    return float((d > 48).mean()*100)


def compare(before, after, out):
    r = {'file': before.stem}
    if not after.exists(): return {**r, 'verdict': 'MISSING'}
    wb, wa = words(before), words(after)
    r['pages'] = [len(wb), len(wa)]
    # letter by letter, so it does not depend on how each library splits the words
    letters = lambda p: collections.Counter(''.join(w[0] for w in p[2]))
    same_text = [letters(a) == letters(b) for a, b in zip(wb, wa)]
    total = lambda pages: sum((letters(p) for p in pages), collections.Counter())
    r['same_text_overall'] = total(wb) == total(wa)
    r['pages_with_same_text'] = sum(same_text)
    shifts = []
    for a, b in zip(wb, wa):
        pool = collections.defaultdict(list)
        for w in b[2]: pool[w[0]].append(w)
        for w in a[2]:
            c = pool.get(w[0])
            if not c: shifts.append(999.); continue
            nearest = min(range(len(c)), key=lambda k: abs(c[k][1]-w[1])+abs(c[k][2]-w[2]))
            z = c.pop(nearest); shifts.append(max(abs(z[1]-w[1]), abs(z[2]-w[2])))
    shifts = np.array(shifts or [0.])
    r['words_within_1pt_pct'] = round(float((shifts <= MAX_SHIFT_PT).mean()*100), 1)
    r['median_shift_pt'] = round(float(np.median(shifts)), 1)
    with tempfile.TemporaryDirectory() as t:
        t = pathlib.Path(t); (t/'a').mkdir(); (t/'b').mkdir()
        ib, ia = images(before, t/'a'), images(after, t/'b')
        px = [pixel_difference(a, b) for a, b in zip(ib, ia)]
        r['worst_page_pixels_pct'] = round(max(px), 2)
        k = int(np.argmax(px))
        side = Image.new('RGB', (ib[k].width+ia[k].width+20, max(ib[k].height, ia[k].height)), 'red')
        side.paste(ib[k], (0, 0)); side.paste(ia[k], (ib[k].width+20, 0)); side.save(out/f'{before.stem}.png')
    same_size = all(a[:2] == b[:2] for a, b in zip(wb, wa))
    if len(wb) != len(wa) or not same_size or not all(same_text): v = 'DIFFERENT'
    elif r['words_within_1pt_pct'] >= MIN_WORDS_PCT and r['worst_page_pixels_pct'] <= MAX_PIXELS_PCT: v = 'MATCH'
    else: v = 'SIMILAR'
    return {**r, 'verdict': v}


def main():
    if len(sys.argv) not in (3, 4): sys.exit(__doc__)
    before, after, out = (pathlib.Path(x) for x in (sys.argv[1:] + ['report'])[:3])
    for d in (before, after):
        if not d.is_dir(): sys.exit(f'Not a folder: {d}')
    os.environ['POPPLER'] = find_poppler()  # the worker processes read it from here
    sys.stdout.reconfigure(errors='replace')
    # the PDFs can be directly in the folder, in subfolders one level down, or both
    groups = [d for d in [before, *sorted(x for x in before.iterdir() if x.is_dir())] if any(d.glob('*.pdf'))]
    if not groups: sys.exit(f'No PDF files in {before}')
    results = {}
    for d in groups:
        name = d.relative_to(before)
        (out/name).mkdir(parents=True, exist_ok=True)
        files = sorted(d.glob('*.pdf'))
        with ProcessPoolExecutor(5) as pool:
            rows = list(pool.map(compare, files, [after/name/f.name for f in files], [out/name]*len(files)))
        results[name.as_posix()] = rows
        if name.name: print(f'\n## {name.as_posix()}')
        width = max(len(r['file']) for r in rows)
        for r in rows:
            if r['verdict'] == 'MISSING': print(f"{'MISSING':<9}  {r['file']}"); continue
            print(f"{r['verdict']:<9}  {r['file']:<{width}}  pages {r['pages'][0]} -> {r['pages'][1]}, "
                  f"same text on {r['pages_with_same_text']}, words in place {r['words_within_1pt_pct']}%, "
                  f"worst page {r['worst_page_pixels_pct']}% pixels")
        extra = sorted({f.name for f in (after/name).glob('*.pdf')} - {f.name for f in files})
        if extra: print('Not compared, only in AFTER:', ', '.join(extra))
    (out/'results.json').write_text(json.dumps(results, ensure_ascii=False, indent=1), encoding='utf8')
    count = collections.Counter(r['verdict'] for rows in results.values() for r in rows)
    print(f"\n{count['MATCH']} of {sum(count.values())} match. Details and images: {out}")


if __name__ == '__main__':
    main()

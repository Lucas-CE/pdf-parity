"""Print the drawing operators of a PDF with 2 decimals: python dump.py file.pdf [page]"""
import sys, pypdf
r = pypdf.PdfReader(sys.argv[1])
for i, p in enumerate(r.pages, 1):
    if len(sys.argv) > 2 and i != int(sys.argv[2]): continue
    print('=== page', i, p.mediabox)
    print(p.get_contents().get_data().decode('latin1'))

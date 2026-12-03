#!/usr/bin/env python3
"""Checks a web-page translation table (res/raw/*_i18n.tsv): every French fragment must exist in the page,
and prints what still looks French after the English pass. Usage: i18n_check.py page.html table.tsv [en|es]"""
import re, sys
page = open(sys.argv[1], encoding='utf-8').read()
rows = [l.rstrip('\n').split('\t') for l in open(sys.argv[2], encoding='utf-8') if l.strip() and not l.startswith('#')]
bad = [r for r in rows if len(r) != 3]
for r in bad: print('BAD ROW', r)
for r in rows:
    if len(r) == 3 and r[0] not in page: print('MISSING', r[0][:90])
col = 2 if len(sys.argv) > 3 and sys.argv[3] == 'es' else 1
out = page
for r in sorted([r for r in rows if len(r) == 3], key=lambda r: -len(r[0])): out = out.replace(r[0], r[col])
open('/tmp/i18n_out.html', 'w', encoding='utf-8').write(out)
body = re.sub(r'<style.*?</style>', '', out, flags=re.S)
for m in sorted(set(re.findall(r"[^'<>]{0,40}(?:[éèàùêâôîç]|\b(?:le|la|les|tu|ton|ta|des|une|est|pas|joueurs?|carte)\b)[^'<>]{0,40}", body))):
    if not re.search(r'[áíóúñ¿¡]', m): print('LEFT?', m.strip()[:100])

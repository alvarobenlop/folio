"""Tablas de resultados a partir de los informes de Gatling.  python loadtest/summary.py A B C D E [--detalle C]"""
import html as h, re, sys, pathlib
sys.stdout.reconfigure(encoding='utf-8')
here = pathlib.Path(__file__).parent
args = sys.argv[1:]
detail = args[args.index('--detalle') + 1] if '--detalle' in args else None
names = args[:args.index('--detalle')] if detail else args

def rows(profile):
    log = (here / f'results/{profile}.log').read_text(encoding='utf-8', errors='replace')
    path = re.findall(r'file:///(\S+index\.html)', log)[-1]
    html = pathlib.Path(path).read_text(encoding='utf-8')
    out = {}
    for block in html.split('<tr id="')[1:]:
        name = re.search(r'class="ellipsed-name">([^<]+)<', block)
        v = [x.replace(',', '').strip() for x in re.findall(r'class="value \w+ col-\d+">([^<]*)<', block)]
        if name and len(v) >= 12: out[h.unescape(name[1]).replace("All Requests", "Todas")] = v
    return out

print('| Perfil | Peticiones | Pet./s | P50 | P95 | P99 | Máx. | Errores |\n|---|---|---|---|---|---|---|---|')
for p in names:
    r = rows(p); v = r["Todas"]
    print(f'| {p} | {v[0]} | {v[4]} | {v[6]} | {v[8]} | {v[9]} | {v[10]} | {v[2]} |')
if detail:
    print('\n| Operación | Peticiones | P50 | P95 | P99 | Máx. |\n|---|---|---|---|---|---|')
    for n, v in sorted(rows(detail).items(), key=lambda x: -float(x[1][8] or 0)): print(f'| {n} | {v[0]} | {v[6]} | {v[8]} | {v[9]} | {v[10]} |')

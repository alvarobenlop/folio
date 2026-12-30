"""Rellena docs/TEST_REPORT.md y docs/E2E_FINAL_REPORT.md con los resultados reales de la última ejecución y guarda el detalle en docs/reports/pruebas.json.
Lee surefire (XML), JaCoCo (CSV), vitest (JSON) y Playwright (JSON).   python tools/testreport.py"""
import csv, datetime, json, pathlib, re, sys
import xml.etree.ElementTree as ET
sys.stdout.reconfigure(encoding='utf-8')
root = pathlib.Path(__file__).parents[1]
stamp = lambda p: datetime.datetime.fromtimestamp(p.stat().st_mtime).strftime('%d/%m/%Y %H:%M')
num = lambda x, d=1: f'{x:.{d}f}'.replace('.', ',')
out, tables = {}, {}

# Backend
suites = []
for f in sorted((root / 'backend/target/surefire-reports').glob('TEST-*.xml')):
    t = ET.parse(f).getroot()
    cases = [{'nombre': c.get('name'), 'segundos': float(c.get('time', 0)), 'estado': 'FALLA' if c.find('failure') is not None or c.find('error') is not None else 'OMITIDA' if c.find('skipped') is not None else 'SUPERADA'} for c in t.findall('testcase')]
    suites.append({'clase': t.get('name').split('.')[-1], 'fecha': stamp(f), 'pruebas': cases})
def count(cases, s): return sum(c['estado'] == s for c in cases)
if suites:
    allc = [c for s in suites for c in s['pruebas']]
    out['backend'] = suites
    tables['backend'] = '| Clase | Pruebas | Superadas | Fallan | Omitidas |\n|---|---|---|---|---|\n' + '\n'.join(f"| {n} | {len(c)} | {count(c, 'SUPERADA')} | {count(c, 'FALLA')} | {count(c, 'OMITIDA')} |" for n, c in [(s['clase'], s['pruebas']) for s in suites] + [('**Total**', allc)]) + f"\n\nEjecutado el {max(s['fecha'] for s in suites)}."

# Cobertura
j = root / 'backend/target/site/jacoco/jacoco.csv'
if j.exists():
    rows = list(csv.DictReader(j.open(encoding='utf-8')))
    crit = re.findall(r"'(\w+)'", re.search(r'CRITICAL = \[(.*?)\]', (root / 'tools/coverage.py').read_text(encoding='utf-8'))[1])
    def pct(rs, k):
        m = sum(int(r[k + '_MISSED']) for r in rs); c = sum(int(r[k + '_COVERED']) for r in rs)
        return 100 * c / (m + c) if m + c else None
    show = lambda x: '·' if x is None else num(x) + ' %'
    pk = {}
    for r in rows: pk.setdefault(r['PACKAGE'].replace('es.folio', '').strip('.') or '(raíz)', []).append(r)
    cl = {c: [r for r in rows if r['CLASS'] == c or r['CLASS'].startswith(c + '.')] for c in crit}
    data = {'total': rows, **pk}
    out['cobertura'] = {'total': {'lineas': pct(rows, 'LINE'), 'ramas': pct(rows, 'BRANCH')}, 'paquetes': {k: {'lineas': pct(v, 'LINE'), 'ramas': pct(v, 'BRANCH')} for k, v in pk.items()}, 'criticas': {k: {'lineas': pct(v, 'LINE'), 'ramas': pct(v, 'BRANCH')} for k, v in cl.items() if v}}
    tb = lambda h, d: f'| {h} | Líneas | Ramas |\n|---|---|---|\n' + '\n'.join(f"| {k} | {show(pct(v, 'LINE'))} | {show(pct(v, 'BRANCH'))} |" for k, v in d if v)
    tables['cobertura'] = tb('Paquete', [('**Total**', rows), *sorted(pk.items())])
    tables['criticas'] = tb('Clase', sorted(cl.items(), key=lambda x: pct(x[1], 'LINE') or 0))

# Interfaz
v = root / 'frontend/test-results/vitest.json'
if v.exists():
    d = json.loads(v.read_text(encoding='utf-8')); fs = []
    for f in d['testResults']: fs.append((pathlib.PurePath(f['name'].replace('\\', '/')).name, f['assertionResults']))
    out['interfaz'] = {n: [{'nombre': a['fullName'], 'estado': a['status']} for a in r] for n, r in fs}
    tables['interfaz'] = '| Archivo | Pruebas | Superadas | Fallan |\n|---|---|---|---|\n' + '\n'.join(f"| {n} | {len(r)} | {sum(a['status'] == 'passed' for a in r)} | {sum(a['status'] == 'failed' for a in r)} |" for n, r in fs + [('**Total**', [a for _, r in fs for a in r])]) + f'\n\nEjecutado el {stamp(v)}.'

# Extremo a extremo
e = root / 'frontend/e2e/.results/report.json'
if e.exists():
    d = json.loads(e.read_text(encoding='utf-8')); rs = []
    def walk(s, file):
        for x in s.get('specs', []):
            r = x['tests'][0]['results']; rs.append({'archivo': file, 'nombre': x['title'], 'estado': {'expected': 'SUPERADA', 'unexpected': 'FALLA', 'flaky': 'INESTABLE', 'skipped': 'OMITIDA'}[x['tests'][0]['status']], 'segundos': sum(y['duration'] for y in r) / 1000})
        for c in s.get('suites', []): walk(c, file)
    for s in d['suites']: walk(s, s['title'])
    out['e2e'] = rs
    tables['e2e'] = '| Prueba | Archivo | Resultado | Segundos |\n|---|---|---|---|\n' + '\n'.join(f"| {r['nombre']} | {r['archivo']} | {r['estado']} | {num(r['segundos'])} |" for r in rs) + f"\n\n**{count(rs, 'SUPERADA')} de {len(rs)} superadas**, {count(rs, 'FALLA')} fallan, {count(rs, 'INESTABLE')} inestables. Ejecutado el {stamp(e)}."

# Recorrido de 27 pasos
def fill(name, tabs):
    doc = root / 'docs' / name; s = doc.read_text(encoding='utf-8')
    for k, t in tabs.items(): s = re.sub(rf'(<!-- tabla:{k} -->\n).*?(<!-- fin -->)', lambda m: m[1] + t + '\n' + m[2], s, flags=re.S)
    doc.write_text(s, encoding='utf-8', newline='\n')
g = root / 'frontend/test-results/recorrido.json'
if g.exists():
    steps = json.loads(g.read_text(encoding='utf-8')); out['recorrido'] = steps
    fill('E2E_FINAL_REPORT.md', {'recorrido': '| Paso | Qué se hace | Segundos | Nota |\n|---|---|---|---|\n' + '\n'.join(f"| {x['n']} | {x['name']} | {num(x['ms'] / 1000)} | {x.get('note', '')} |" for x in steps) + f"\n\n**{len(steps)} de 27 pasos superados.** Ejecutado el {stamp(g)}."})

(root / 'docs/reports').mkdir(exist_ok=True)
(root / 'docs/reports/pruebas.json').write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding='utf-8', newline='\n')
fill('TEST_REPORT.md', tables)
for k in ('backend', 'cobertura', 'interfaz'): print(tables.get(k, f'{k}: sin resultados').split('\n\n')[0].split('\n')[-1 if k != 'cobertura' else 2])
if 'e2e' in tables: print(tables['e2e'].split('\n')[-1])

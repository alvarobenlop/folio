"""Rellena docs/STRESS_REPORT.md con las pruebas de estrés hechas contra Docker y guarda el detalle en docs/performance/docker.json.
Lee loadtest/results/docker-<prueba>.log, -servidor.csv, -docker.txt y -consistencia.txt.   python loadtest/estres.py"""
import csv, json, pathlib, re, sys
sys.stdout.reconfigure(encoding='utf-8')
here = pathlib.Path(__file__).parent
res = here / 'results'
src = (here / 'export.py').read_text(encoding='utf-8')
ns = {'__file__': str(here / 'export.py'), '__name__': 'export'}
exec(src[:src.index('summary, tables')], ns)  # las mismas funciones de lectura que el informe de rendimiento
report, level, es = ns['report'], ns['level'], ns['es']


def containers(name):
    """Memoria (MB) y CPU de cada contenedor, cada pocos segundos."""
    out, f = [], res / f'{name}-docker.txt'
    for line in f.read_text(encoding='utf-8').splitlines() if f.exists() else []:
        t, _, rest = line.partition(' ')
        row = {}
        for m in re.finditer(r'[\w-]+?-(app|db|files|clamav|mail)-1=([\d.]+)(GiB|MiB|KiB|B) / [^=]+=([\d.]+)%', rest):
            row[m[1]] = (float(m[2]) * {'GiB': 1024, 'MiB': 1, 'KiB': 1 / 1024, 'B': 0}[m[3]], float(m[4]))
        if row: out.append((int(t) * 1000, row))
    return out


def load(name):
    _, ops, charts = report(name)
    server = list(csv.DictReader((res / f'{name}-servidor.csv').open(encoding='utf-8')))
    return ops, charts, server, containers(name)


def between(data, a, b):
    ops, charts, server, dk = data
    r = level(charts, server, a, b)
    seen = [x for t, x in dk if a <= t <= b]
    peak = lambda k, i: max([x[k][i] for x in seen if k in x] or [0])
    # Contados uno a uno: en un tramo atascado faltan segundos enteros y una media los escondería.
    ok, ko = (sum(v for t, v in charts[k].items() if a <= int(t) <= b) for k in ('ok', 'ko'))
    r = {**r, 'req_s': (ok + ko) / ((b - a) / 1000), 'errores': round(ko)}
    return {**r, 'app_mb': peak('app', 0), 'db_mb': peak('db', 0), 'clamav_mb': peak('clamav', 0), 'app_cpu': peak('app', 1), 'db_cpu': peak('db', 1)}


def stairs(name, seconds, levels):
    data = load(name)
    at, rows = int(min(data[1]['ok'], key=int)), []
    for n in levels:
        at += 8000
        rows.append({'personas': n, **between(data, at + 2000, at + seconds * 1000 - 1000)})
        at += seconds * 1000
    return rows


HEAD = '| Personas a la vez | Peticiones/s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo | Peticiones en espera | Memoria: aplicación y base |\n|---|---|---|---|---|---|---|---|---|---|\n'
line = lambda r: f"| {es(r['personas'])} | {es(r['req_s'])} | {es(r['p50'])} | {es(r['p95'])} | {es(r['p99'])} | {es(r['max'])} | {es(r['errores'])} | {es(r['cpu'])} % | {es(r['espera'])} | {es(r['app_mb'])} y {es(r['db_mb'])} MB |"
tables, out = {}, {}
for key, name, seconds, levels in (('funciones', 'docker-funciones', 40, (5, 10, 20, 40, 60)), ('funciones-2gb', 'docker-funciones-2gb', 40, (5, 10, 20, 40, 60)), ('limite', 'docker-limite', 30, (200, 400, 600, 800, 1000, 1500, 2000))):
    if (res / f'{name}.log').exists():
        out[key] = stairs(name, seconds, levels)
        tables[key] = HEAD + '\n'.join(map(line, out[key]))

ops = report('docker-funciones')[1]
out['operaciones'] = ops
tables['operaciones'] = '| Operación | Veces | P50 | P95 | P99 | Máx. | Errores |\n|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {n} | {es(v['total'])} | {es(v['p50'])} | {es(v['p95'])} | {es(v['p99'])} | {es(v['max'])} | {es(v['ko'])} |" for n, v in sorted(ops.items(), key=lambda x: (x[0] != 'Todas', -x[1]['p95'])))

rows = []
for title, name in (('Con JIT', 'docker-corta-jit'), ('Sin JIT, código final', 'docker-corta')):
    o = report(name)[1]
    out[name] = o
    rows.append(f"| {title} | " + ' | '.join(f"{es(o[k]['p95'])} y {es(o[k]['max'])}" for k in ('Buscador general', 'Inicio', 'Lista de expedientes', 'Todas')) + ' |')
tables['jit'] = '| PostgreSQL | Buscador: P95 y máx. | Inicio | Lista de expedientes | Todas |\n|---|---|---|---|---|\n' + '\n'.join(rows)

if (res / 'docker-caidas.log').exists():
    o = report('docker-caidas')[1]
    before, after = (dict((k, int(v)) for k, v in re.findall(r'(\w+)=(\d+)', l)) for l in (res / 'docker-caidas-cuentas.txt').read_text(encoding='utf-8').splitlines()[:2])
    pairs = (('Clientes', 'Alta de cliente', 'clientes'), ('Documentos', 'Subir documento de 50 KB', 'documentos'), ('Facturas emitidas', 'Emitir factura', 'facturas'), ('Cobros, enviados dos veces cada uno', 'Cobro', 'cobros'), ('Actuaciones', 'Registrar actuación', 'actuaciones'))
    out['caidas'] = [{'dato': a, 'confirmados': int(o[b]['ok']), 'guardados': after[c] - before[c]} for a, b, c in pairs]
    tables['caidas'] = '| Dato | Confirmados a la persona | Guardados |\n|---|---|---|\n' + '\n'.join(f"| {r['dato']} | {es(r['confirmados'])} | {es(r['guardados'])} |" for r in out['caidas'])

if (res / 'docker-resistencia.log').exists():
    data = load('docker-resistencia')
    a, b, parts = int(min(data[1]['ok'], key=int)) + 12_000, int(max(data[1]['ok'], key=int)), 5
    out['resistencia'] = []
    for i in range(parts):
        lo, hi = a + (b - a) * i / parts, a + (b - a) * (i + 1) / parts
        heap = [float(x['heap_mb']) for x in data[2] if lo <= float(x['epoch_ms']) <= hi]
        out['resistencia'].append({'tramo': f'{round((lo - a) / 60000)} a {round((hi - a) / 60000)} min', 'heap_min': min(heap), 'hilos': max(float(x['hilos']) for x in data[2] if lo <= float(x['epoch_ms']) <= hi), **between(data, lo, hi)})
    tables['resistencia'] = '| Tramo | Peticiones/s | P50 | P95 | P99 | Máx. | Errores | Memoria mínima del montón | Hilos | Contenedor de la aplicación | Base |\n|---|---|---|---|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {r['tramo']} | {es(r['req_s'])} | {es(r['p50'])} | {es(r['p95'])} | {es(r['p99'])} | {es(r['max'])} | {es(r['errores'])} | {es(r['heap_min'])} MB | {es(r['hilos'])} | {es(r['app_mb'])} MB | {es(r['db_mb'])} MB |" for r in out['resistencia'])
    out['resistencia_total'] = data[0]['Todas']
    v = data[0]['Todas']
    tables['resistencia-total'] = f"En total, {es(v['total'])} peticiones, {es(v['ko'])} errores, P95 de {es(v['p95'])} ms y P99 de {es(v['p99'])}."

checks = {p.stem.replace('docker-', '').replace('-consistencia', ''): (len(re.findall(r'\| t\s*$', p.read_text(encoding='utf-8'), re.M)), len(re.findall(r'\| f\s*$', p.read_text(encoding='utf-8'), re.M))) for p in sorted(res.glob('docker-*-consistencia.txt'))}
out['consistencia'] = checks
tables['consistencia'] = '| Después de | Comprobaciones correctas | Incorrectas |\n|---|---|---|\n' + '\n'.join(f'| {k} | {a} | {b} |' for k, (a, b) in checks.items())

(here.parent / 'docs/performance/docker.json').write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding='utf-8', newline='\n')
doc = here.parent / 'docs/STRESS_REPORT.md'
if doc.exists():
    s = doc.read_text(encoding='utf-8')
    for k, t in tables.items(): s = re.sub(rf'(<!-- tabla:{k} -->\n).*?(<!-- fin -->)', lambda m: m[1] + t + '\n' + m[2], s, flags=re.S)
    doc.write_text(s, encoding='utf-8', newline='\n')
for k, t in tables.items(): print(f'\n[{k}]\n{t}')

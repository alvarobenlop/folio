"""Pasa los resultados de Gatling y del servidor a docs/performance (JSON y CSV) y rellena las tablas de docs/PERFORMANCE_REPORT.md.
Ninguna cifra del informe se escribe a mano.   python loadtest/export.py A B C D E"""
import csv, datetime, html as h, json, pathlib, re, statistics, sys
sys.stdout.reconfigure(encoding='utf-8')
here = pathlib.Path(__file__).parent
out = here.parent / 'docs/performance'
out.mkdir(parents=True, exist_ok=True)
es = lambda x, d=0: f'{x:,.{d}f}'.replace(',', ' ').replace('.', ',').replace(' ', '.')

def report(profile):
    log = (here / f'results/{profile}.log').read_text(encoding='utf-8', errors='replace')
    path = pathlib.Path(re.findall(r'file:///(\S+index\.html)', log)[-1])
    page = path.read_text(encoding='utf-8')
    ops = {}
    for block in page.split('<tr id="')[1:]:
        name = re.search(r'class="ellipsed-name">([^<]+)<', block)
        v = [x.replace(',', '').strip() for x in re.findall(r'class="value \w+ col-\d+">([^<]*)<', block)]
        if name and len(v) >= 12: ops[h.unescape(name[1]).replace('All Requests', 'Todas')] = dict(zip(['total', 'ok', 'ko', 'ko_pct', 'req_s', 'min', 'p50', 'p75', 'p95', 'p99', 'max', 'mean'], map(lambda x: float(x or 0), v)))
    charts = {}
    for block in page.split('new Highcharts.')[1:]:
        for name, data in re.findall(r"name: '([^']+)',\s*data: \[\s*(\[.*?\])\s*,?\s*\]", block, re.S):
            key = {'min': 'min', '50%': 'p50', '95%': 'p95', '99%': 'p99', 'max': 'max', 'OK': 'ok', 'KO': 'ko', 'All users': 'usuarios'}.get(name)
            if key: charts.setdefault(key, {t: float(v) for t, v in re.findall(r'\[(\d+),\s*([\d.]+)\]', data)})
    return path.parent.name, ops, charts

def level(charts, server, a, b):
    """Resumen de un tramo de segundos: media ponderada no; mediana y peor segundo de los percentiles por segundo."""
    ts = [t for t in charts['p95'] if a <= int(t) <= b]
    # Las series vienen en peticiones por segundo. En las pruebas largas Gatling agrupa el tiempo en 1.000 puntos: se usa la media, no la suma.
    rate = lambda k: statistics.mean(charts[k].get(t, 0) for t in ts)
    secs = (b - a) / 1000; n = (rate('ok') + rate('ko')) * secs
    s = [x for x in server if a <= float(x['epoch_ms']) <= b]
    return {'peticiones': int(n), 'req_s': rate('ok') + rate('ko'), 'errores': round(sum(charts['ko'].get(t, 0) for t in ts)) if len(ts) >= secs * .95 else round(rate('ko') * secs), 'p50': statistics.median(charts['p50'][t] for t in ts), 'p95': statistics.median(charts['p95'][t] for t in ts),
            'p99': statistics.median(charts['p99'][t] for t in ts), 'max': max(charts['max'][t] for t in ts), 'cpu': 100 * max([float(x['cpu_equipo']) for x in s] or [0]), 'conexiones': max([float(x['conexiones_activas']) for x in s] or [0]), 'espera': max([float(x['conexiones_en_espera']) for x in s] or [0])}

summary, tables = {}, {}
for p in sys.argv[1:]:
    run, ops, charts = report(p)
    server_csv = here / f'results/{p}-servidor.csv'
    server = list(csv.DictReader(server_csv.open(encoding='utf-8'))) if server_csv.exists() else []
    summary[p] = {'informe_gatling': run, 'operaciones': ops}
    with (out / f'{p}-por-segundo.csv').open('w', newline='', encoding='utf-8') as f:
        w = csv.writer(f); keys = [k for k in ('usuarios', 'ok', 'ko', 'min', 'p50', 'p95', 'p99', 'max') if k in charts]; w.writerow(['epoch_ms', *keys])
        for t in sorted(charts['ok']): w.writerow([t, *[charts[k].get(t, '') for k in keys]])
    if server: (out / f'{p}-servidor.csv').write_text(server_csv.read_text(encoding='utf-8'), encoding='utf-8', newline='\n')
    (out / f'{p}-servidor.md').write_text((here / f'results/{p}.md').read_text(encoding='utf-8'), encoding='utf-8', newline='\n')
    tables['operaciones-' + p] = '| Operación | Peticiones | Media | P50 | P95 | P99 | Máx. | Errores |\n|---|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {n} | {es(v['total'])} | {es(v['mean'])} | {es(v['p50'])} | {es(v['p95'])} | {es(v['p99'])} | {es(v['max'])} | {es(v['ko'])} |" for n, v in sorted(ops.items(), key=lambda x: -x[1]['p95']))
    final = (here / f'results/{p}.txt'); text = final.read_text(encoding='cp1252', errors='replace') if final.exists() else ''
    if text: (out / 'originales').mkdir(exist_ok=True); (out / 'originales' / f'{p}.txt').write_text(text, encoding='utf-8', newline='\n')
    codes = {'200': int(ops['Todas']['ok'])}
    for code, n in re.findall(r'found (\d{3})\s+([\d,]+)\s+\(', text): codes[code] = codes.get(code, 0) + int(n.replace(',', ''))
    esperados = int(ops.get('Por encima del límite', {}).get('ok', 0))  # en G el 429 es la respuesta correcta
    if esperados: codes['200'] -= esperados; codes['429'] = codes.get('429', 0) + esperados
    codes['otros'] = int(ops['Todas']['total']) - sum(codes.values())
    md = (here / f'results/{p}.md').read_text(encoding='utf-8')
    val = lambda n: [float(x.replace(',', '.')) for x in re.search(re.escape(n) + r' \| ([\d,]+) \| ([\d,]+) \| ([\d,]+)', md).groups()]
    summary[p]['codigos_http'] = codes
    summary[p]['servidor'] = {k: dict(zip(('media', 'p95', 'max'), val(n))) for k, n in (('cpu_aplicacion', 'CPU de la aplicación (%)'), ('cpu_equipo', 'CPU del equipo (%)'), ('heap_mb', 'Memoria heap usada (MB)'), ('conexiones', 'Conexiones activas a la base de datos'), ('espera', 'Peticiones esperando conexión'))}
    summary[p]['tiempos_agotados'] = len(re.findall(r'(?i)timeout', text))
    if p == 'D' or p == 'F':
        t0 = int(min(charts['ok'])); rows = []; at = t0
        for peak in (100, 200, 300, 400, 500, 600):
            at += 25_000; r = level(charts, server, at + 3000, at + 43_000); back = level(charts, server, at + 55_000, at + 63_000) if peak < 600 else None
            rows.append({'usuarios': peak, **r, 'p95_al_volver_a_20': back and back['p95']}); at += 50_000
        summary[p]['picos'] = rows
        tables['picos' if p == 'D' else 'picos-F'] = '| Usuarios | Pet./s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo (máx.) | Conexiones activas (máx.) | En espera (máx.) | P95 al volver a 20 |\n|---|---|---|---|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {r['usuarios']} | {es(r['req_s'])} | {es(r['p50'])} | {es(r['p95'])} | {es(r['p99'])} | {es(r['max'])} | {r['errores']} | {es(r['cpu'])} % | {es(r['conexiones'])} | {es(r['espera'])} | {es(r['p95_al_volver_a_20']) if r['p95_al_volver_a_20'] else '·'} |" for r in rows)
    if p == 'E' and server:
        t = [float(x['epoch_ms']) for x in server]; a, b = t[0], t[-1]; parts = 6; rows = []
        for i in range(parts):
            lo, hi = a + (b - a) * i / parts, a + (b - a) * (i + 1) / parts
            s = [x for x in server if lo <= float(x['epoch_ms']) <= hi]; l = level(charts, server, lo, hi)
            rows.append({'tramo': f'{round((lo - a) / 60000)} a {round((hi - a) / 60000)} min', 'heap_min_mb': min(float(x['heap_mb']) for x in s), 'heap_max_mb': max(float(x['heap_mb']) for x in s), 'hilos_max': max(float(x['hilos']) for x in s), 'esperas_agotadas': float(s[-1]['esperas_agotadas']), **l})
        summary[p]['tramos'] = rows
        tables['resistencia'] = '| Tramo | Pet./s | P50 | P95 | P99 | Errores | Heap mín. tras limpiar (MB) | Heap máx. (MB) | Hilos | Conexiones activas (máx.) | Esperas agotadas |\n|---|---|---|---|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {r['tramo']} | {es(r['req_s'])} | {es(r['p50'])} | {es(r['p95'])} | {es(r['p99'])} | {r['errores']} | {es(r['heap_min_mb'])} | {es(r['heap_max_mb'])} | {es(r['hilos_max'])} | {es(r['conexiones'])} | {es(r['esperas_agotadas'])} |" for r in rows)

saved = out / 'resultados.json'
merged = {**(json.loads(saved.read_text(encoding='utf-8')) if saved.exists() else {}), **summary}
saved.write_text(json.dumps(merged, ensure_ascii=False, indent=1), encoding='utf-8', newline='\n')
with (out / 'resultados.csv').open('w', newline='', encoding='utf-8') as f:
    w = csv.writer(f); w.writerow(['perfil', 'operacion', 'total', 'ok', 'ko', 'ko_pct', 'req_s', 'min', 'p50', 'p75', 'p95', 'p99', 'max', 'media'])
    for p, d in merged.items():
        for n, v in d['operaciones'].items(): w.writerow([p, n, *[f'{x:g}' for x in v.values()]])
row = lambda p, v: f"| {p} | {es(v['total'])} | {es(v['req_s'], 1)} | {es(v['mean'])} | {es(v['p50'])} | {es(v['p95'])} | {es(v['p99'])} | {es(v['max'])} | {es(v['ko'])} |"
head = '| Perfil | Peticiones | Pet./s | Media | P50 | P95 | P99 | Máx. | Errores |\n|---|---|---|---|---|---|---|---|---|\n'
tables['servidor'] = '| Perfil | CPU de la aplicación, media y máx. | CPU del equipo, media y máx. | Heap máx. (MB) | Conexiones máx. | En espera máx. | HTTP 200 | HTTP 429 | Otros | Tiempos agotados |\n|---|---|---|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {p} | {es(d['servidor']['cpu_aplicacion']['media'], 1)} y {es(d['servidor']['cpu_aplicacion']['max'], 1)} % | {es(d['servidor']['cpu_equipo']['media'], 1)} y {es(d['servidor']['cpu_equipo']['max'], 1)} % | {es(d['servidor']['heap_mb']['max'])} | {es(d['servidor']['conexiones']['max'])} | {es(d['servidor']['espera']['max'])} | {es(d['codigos_http']['200'])} | {es(d['codigos_http'].get('429', 0))} | {es(d['codigos_http']['otros'])} | {d['tiempos_agotados']} |" for p, d in sorted(merged.items()) if p in 'ABCDEFG' and 'servidor' in d)
tables['resumen'] = head + '\n'.join(row(p, merged[p]['operaciones']['Todas']) for p in 'ABCDEF' if p in merged)
if 'corta-antes' in merged and 'corta-despues' in merged: tables['comparativa'] = head + '\n'.join(row(n, merged[p]['operaciones']['Todas']) for n, p in (('Con V4 (sin V5)', 'corta-antes'), ('Con V5', 'corta-despues')))
if {'corta-despues', 'corta-regresion', 'corta-final', 'G', 'G-final'} <= merged.keys():
    # Mismo escenario antes y después de cambiar la búsqueda del asistente.
    ops = [merged[p]['operaciones'] for p in ('corta-despues', 'corta-regresion', 'corta-final')]
    tables['final'] = '| Operación | Antes, P95 y P99 | Primer intento, P95 y P99 | Código final, P95 y P99 |\n|---|---|---|---|\n' + '\n'.join(f"| {n} | " + ' | '.join(f"{es(o[n]['p95'])} y {es(o[n]['p99'])}" for o in ops) + ' |' for n, v in sorted(ops[1].items(), key=lambda x: -x[1]['p95']))
    ops = [merged[p]['operaciones'] for p in ('G', 'G-final')]
    tables['final-G'] = '| Operación | Antes: P50, P95 y máx. | Código final: P50, P95 y máx. |\n|---|---|---|\n' + '\n'.join(f"| {n} | " + ' | '.join(f"{es(o[n]['p50'])}, {es(o[n]['p95'])} y {es(o[n]['max'])}" for o in ops) + ' |' for n in ops[0])
if {'corta-antes', 'corta-despues', 'C'} <= merged.keys():
    ops = {p: merged[p]['operaciones'] for p in ('corta-antes', 'corta-despues', 'C')}
    tables['comparativa-operaciones'] = '| Operación | P95 con V4 | P95 con V5 | P95 en el perfil C |\n|---|---|---|---|\n' + '\n'.join(f"| {n} | {es(v['p95'])} | {es(ops['corta-despues'][n]['p95'])} | {es(ops['C'][n]['p95'])} |" for n, v in sorted(ops['corta-antes'].items(), key=lambda x: -x[1]['p95']))
if {'A', 'B', 'C', 'D'} <= merged.keys():
    ia = 'Asistente (modo local)'
    tables['ia'] = '| Perfil | Consultas | Respondidas | Rechazadas por el límite | P50 | P95 | Máx. |\n|---|---|---|---|---|---|---|\n' + '\n'.join(f"| {p} | {es(v['total'])} | {es(v['ok'])} | {es(v['ko'])} | {es(v['p50'])} | {es(v['p95'])} | {es(v['max'])} |" for p in 'ABCDEF' if p in merged for v in [merged[p]['operaciones'][ia]])
doc = here.parent / 'docs/PERFORMANCE_REPORT.md'
if doc.exists():
    s = doc.read_text(encoding='utf-8')
    for k, t in tables.items(): s = re.sub(rf'(<!-- tabla:{k} -->\n).*?(<!-- fin -->)', lambda m: m[1] + t + '\n' + m[2], s, flags=re.S)
    doc.write_text(s, encoding='utf-8', newline='\n')
print(tables['resumen'])
for k in ('picos', 'resistencia', 'comparativa', 'comparativa-operaciones', 'ia'):
    if k in tables: print('\n' + tables[k])

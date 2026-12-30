"""Compara los festivos guardados (V3 y posteriores) con las tablas oficiales del BOE, comunidad a comunidad.  python tools/festivos.py"""
import pathlib, re, sys, urllib.request, xml.etree.ElementTree as ET
sys.stdout.reconfigure(encoding='utf-8')
SOURCES = {2026: 'BOE-A-2025-21667', 2027: 'BOE-A-2026-21254'}
CODES = dict(zip(['Andalucía', 'Aragón', 'Asturias', 'Illes Balears', 'Canarias', 'Cantabria', 'Castilla-La Mancha', 'Castilla y León', 'Cataluña', 'Extremadura', 'Galicia', 'Com. Madrid',
                  'Región Murcia', 'C. Foral Navarra', 'País Vasco', 'La Rioja', 'Comunitat Valenciana', 'Ciudad de Ceuta', 'Ciudad de Melilla'], range(19)))
MONTHS = ['Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio', 'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre']
mig = pathlib.Path(__file__).parent.parent / 'backend/src/main/resources/db/migration'
sql = '\n'.join(f.read_text(encoding='utf-8') for f in sorted(mig.glob('V*.sql')))
cal = {m[1]: (m[2], m[4]) for m in re.finditer(r"holiday_calendars \([^)]*\) values \('([0-9a-f-]+)', null, '(\w+)', (null|'(?:[^']*)'), '([^']*)'", sql)}
days = {}
for m in re.finditer(r"\('([0-9a-f-]{36})', '(\d{4}-\d\d-\d\d)', '([^']*)'\)", sql): days.setdefault(m[1], {})[m[2]] = m[3]
national = {d for c, (s, n) in cal.items() if s == 'NACIONAL' for d in days[c]}
norm = lambda s: re.sub(r'[^a-záéíóúñ ]', '', re.sub(r'^(comunidad foral de|c\. foral|comunidad|ciudad|región|principado|com|c)\b( autónoma)?( de)?', '', s.lower())).replace(' de ', ' ').strip()
region = {norm(n): days[c] for c, (s, n) in cal.items() if s == 'AUTONOMICO'}
bad = checked = 0
for year, boe in SOURCES.items():
    root = ET.fromstring(urllib.request.urlopen(f'https://www.boe.es/diario_boe/xml.php?id={boe}', timeout=30).read())
    table = next(t for t in root.iter('table') if 'Andaluc' in ''.join(t.itertext()))
    rows = [[' '.join(''.join(c.itertext()).split()) for c in r if c.tag in ('td', 'th')] for r in table.iter('tr')]
    names = [re.sub(r'\s*\(\d\)', '', x) for x in next(r for r in rows if 'Andalucía' in r)]
    official, month = {n: set() for n in names}, 0
    for r in rows:
        if len(r) < 20: continue
        if r[0] in MONTHS: month = MONTHS.index(r[0]) + 1; continue
        d = re.match(r'(\d+)', r[0])
        for n, mark in zip(names, r[1:]):
            if d and mark: official[n].add(f'{year}-{month:02}-{int(d[1]):02}')
    for n in names:
        mine = region.get(norm(n))
        if mine is None: print('Sin calendario para', n, norm(n), sorted(region)); bad += 1; continue
        ours = {d for d in national | set(mine) if d.startswith(str(year))}
        checked += len(official[n])
        if ours != official[n]: bad += 1; print(year, n, '| solo BOE:', sorted(official[n] - ours), '| solo Folio:', sorted(ours - official[n]))
    print(year, boe, '·', len(names), 'territorios')
    for p in root.find('texto').iter('p'):
        t = ''.join(p.itertext()).strip()
        if re.search(r'Canarias|Catal|Arán|isla', t) and 'Vista' not in t: print('  nota', t[:1200])
print(checked, 'marcas comprobadas,', bad, 'diferencias'); sys.exit(bool(bad))

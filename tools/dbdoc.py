"""Genera docs/DATABASE.md a partir de las migraciones.  python tools/dbdoc.py"""
import re, pathlib
root = pathlib.Path(__file__).parent.parent
mig = root / 'backend/src/main/resources/db/migration'
sql = (mig / 'V1__schema.sql').read_text(encoding='utf-8')
# V6 añade una tabla; el resto de las migraciones cambian políticas o datos.
v6 = (mig / 'V6__legal_texts.sql').read_text(encoding='utf-8')
sql += '\n-- ---------- Normativa ----------\n' + v6[v6.index('create table'):v6.index('insert into')]
intro = (root / 'docs/database-intro.md').read_text(encoding='utf-8')

def split(body):
    out, depth, quote, cur = [], 0, False, ''
    for ch in body:
        if ch == "'": quote = not quote
        if not quote: depth += (ch == '(') - (ch == ')')
        if ch == ',' and depth == 0 and not quote: out.append(cur.strip()); cur = ''
        else: cur += ch
    return [re.sub(r'\s+', ' ', x) for x in out + [cur.strip()] if x]

sections, tables, edges = [], {}, set()
pos = [(m.start(), m[1].strip()) for m in re.finditer(r'^-- -{5,} (.+?) -{5,}', sql, re.M)]
for m in re.finditer(r'^create table (\w+) \(', sql, re.M):
    rest = re.sub(r'--[^\n]*', '', sql[m.end():])
    depth, quote, end = 1, False, 0
    while depth:
        ch = rest[end]
        if ch == "'": quote = not quote
        if not quote: depth += (ch == '(') - (ch == ')')
        end += 1
    name, body = m[1], rest[:end - 1]
    section = [t for p, t in pos if p < m.start()][-1]
    cols, rules = [], []
    for it in split(body):
        if re.match(r'(primary key|unique|check|foreign key|constraint|exclude)\b', it): rules.append(it)
        else: cols.append(it)
        for r in re.findall(r'references (\w+)', it):
            if r not in ('organizations', name): edges.add((section, r, name))
    idx = [re.sub(r'\s+', ' ', i[0]) for i in re.finditer(rf'^create (?:unique )?index \w+ on {name} [^;]*', sql, re.M)]
    tables.setdefault(section, []).append((name, cols, rules, idx))

out = [intro.rstrip(), '', '## Diagramas de relaciones', '', 'Uno por área. Todas las tablas con `org_id` dependen además de `organizations`; no se dibuja para que se lea.', '']
for s in tables:
    e = sorted({(a, b) for sec, a, b in edges if sec == s})
    if not e: continue
    out += [f'### {s}', '', '```mermaid', 'erDiagram'] + [f'  {a} ||--o{{ {b} : ""' for a, b in e] + ['```', '']
out += ['## Tablas', '', 'Generado con `python tools/dbdoc.py` a partir de `V1__schema.sql` y `V6__legal_texts.sql`. V6 añade además `provisions text[]` a `deadline_rules`.', '']
for s, ts in tables.items():
    out += [f'### {s}', '']
    for n, cols, rules, idx in ts:
        out += [f'#### {n}', '', '```sql'] + [f'{c}' for c in cols] + ([''] + rules if rules else []) + ([''] + idx if idx else []) + ['```', '']
(root / 'docs/DATABASE.md').write_text('\n'.join(out), encoding='utf-8', newline='\n')
print(sum(len(t) for t in tables.values()), 'tablas')

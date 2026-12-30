"""Genera la lista de rutas de docs/API.md a partir de los controladores.  python tools/apidoc.py"""
import re, pathlib
root = pathlib.Path(__file__).parent.parent
src = root / 'backend/src/main/java/es/folio'
rows = {}
for f in sorted(src.rglob('*Controller.java')):
    s = f.read_text(encoding='utf-8')
    head = s[:s.index('class ')]
    base = (re.search(r'@RequestMapping\("([^"]+)"\)', head) or [0, ''])[1]
    whole = (re.search(r'@Can\("([^"]+)"', head) or [0, None])[1]
    for m in re.finditer(r'^    @(Get|Post|Put|Delete)Mapping(?:\((?:value = )?"([^"]*)"[^\n]*\)|[^\n]*)\n((?:    @[^\n]*\n)*)', s, re.M):
        own = re.search(r'@Can\("([^"]+)"', m[3])
        path = base + (m[2] or '')
        need = own[1] if own else whole or ('portal' if path.startswith('/api/portal') else '')
        rows.setdefault(f.parent.name, []).append((path, m[1].upper(), need))
doc = root / 'docs/API.md'
text = doc.read_text(encoding='utf-8')
out = []
for pkg, r in rows.items():
    out += [f'### {pkg}', '', '| Método | Ruta | Permiso |', '|---|---|---|'] + [f'| {v} | `{p}` | {f"`{n}`" if n else "—"} |' for p, v, n in sorted(set(r))] + ['']
mark = '<!-- rutas -->'
doc.write_text(text.split(mark)[0] + mark + '\n\n' + '\n'.join(out), encoding='utf-8', newline='\n')
print(sum(map(len, rows.values())), 'rutas')

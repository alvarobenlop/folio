"""Descarga del BOE el texto consolidado literal de cada precepto citado por las reglas de plazos.
python tools/boe.py            compara con docs/legal/preceptos.json y avisa si algo ha cambiado
python tools/boe.py --guardar  actualiza el archivo"""
import datetime, json, pathlib, sys, urllib.request, xml.etree.ElementTree as ET
sys.stdout.reconfigure(encoding='utf-8')
LAWS = {
    'LEC': ('BOE-A-2000-323', [130, 131, 133, 135, 151, 162, 404, 438, 452, 458, 815, 818]),
    'LOPJ': ('BOE-A-1985-12666', [182, 183, 184, 185]),
    'LRJS': ('BOE-A-2011-15936', [43, 103, 194]),
    'ET': ('BOE-A-2015-11430', [59]),
    'LJCA': ('BOE-A-1998-16718', [46, 79, 85, 89, 128]),
    'LPAC': ('BOE-A-2015-10565', [30, 43, 122, 124]),
    'LECRIM': ('BOE-A-1882-6036', [201, 211, 212]),
}
API = 'https://www.boe.es/datosabiertos/api/legislacion-consolidada/id/{}/texto/'
out = pathlib.Path(__file__).parent.parent / 'docs/legal/preceptos.json'

def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers={'Accept': 'application/xml'}), timeout=30) as r:
        return ET.fromstring(r.read())

def iso(d): return f'{d[:4]}-{d[4:6]}-{d[6:]}' if d and len(d) == 8 else None

today = datetime.date.today().isoformat()
found = []
for law, (boe, articles) in LAWS.items():
    index = {b.findtext('titulo').strip().lower().replace('\xa0', ' ').rstrip('.'): b.findtext('id') for b in get(API.format(boe) + 'indice').iter('bloque')}
    for n in articles:
        spelled = 'artículo ciento ochenta y ' + {182: 'dos', 183: 'tres', 184: 'cuatro', 185: 'cinco'}.get(n, '-')
        block = index.get(f'artículo {n}') or index.get(spelled) or next((i for t, i in index.items() if t.startswith(f'artículo {n}.')), None)
        if not block: print(f'SIN BLOQUE {law} {n}', [t for t in index if str(n) in t][:4]); continue
        versions = [v for v in get(API.format(boe) + 'bloque/' + block).iter('version') if (iso(v.get('fecha_vigencia')) or '') <= today]
        v = max(versions, key=lambda x: (x.get('fecha_vigencia') or '', x.get('fecha_publicacion')))
        text = '\n'.join(''.join(p.itertext()).strip() for p in v.findall('p') if not (p.get('class') or '').startswith('nota'))
        found.append({'law': law, 'article': str(n), 'text': text, 'validFrom': iso(v.get('fecha_vigencia')), 'amendedBy': v.get('id_norma'), 'url': f'https://www.boe.es/buscar/act.php?id={boe}#{block}'})
old = {(x['law'], x['article']): x for x in json.loads(out.read_text(encoding='utf-8'))['articles']} if out.exists() else {}
changed = [f"{x['law']} {x['article']}" for x in found if old.get((x['law'], x['article']), {}).get('text') != x['text']]
print(len(found), 'preceptos;', 'cambios respecto a lo guardado: ' + (', '.join(changed) or 'ninguno') if old else 'primera descarga')
if '--guardar' in sys.argv:
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps({'consultedOn': today, 'articles': found}, ensure_ascii=False, indent=1), encoding='utf-8', newline='\n')
elif changed and old: sys.exit(1)

"""Genera la tabla de reglas de docs/LEGAL_COMPLIANCE_REPORT.md a partir de las migraciones y del texto guardado del BOE.  python tools/legaldoc.py"""
import json, pathlib, re, sys
sys.stdout.reconfigure(encoding='utf-8')
root = pathlib.Path(__file__).parent.parent
mig = root / 'backend/src/main/resources/db/migration'
laws = {f"{a['law']} {a['article']}": a for a in json.loads((root / 'docs/legal/preceptos.json').read_text(encoding='utf-8'))['articles']}
prov = {m[1]: re.findall(r"'([^']+)'", m[2]) for m in re.finditer(r"\('([A-Z_]+)', array\[([^\]]+)\]\)", (mig / 'V6__legal_texts.sql').read_text(encoding='utf-8'))}
# Frase del precepto principal que fija la duración: se copia del texto guardado, no se redacta.
KEY = {'LEC_CONTESTACION_ORDINARIO': 'veinte días', 'LEC_CONTESTACION_VERBAL': 'diez días', 'LEC_REPOSICION': 'cinco días', 'LEC_APELACION': 'veinte días', 'LEC_MONITORIO_OPOSICION': 'veinte días', 'LEC_MONITORIO_IMPUGNACION': 'diez días',
       'LEC_MONITORIO_DEMANDA': 'un mes', 'PROCESAL_DIAS': 'se excluirán los inhábiles', 'PROCESAL_URGENTE': 'agosto', 'LRJS_DESPIDO': 'veinte días', 'LRJS_SUPLICACION_ANUNCIO': 'cinco días', 'LJCA_CONTENCIOSO': 'dos meses', 'LJCA_REPOSICION': 'cinco días',
       'LJCA_APELACION': 'quince días', 'LJCA_CASACION': 'treinta días', 'LPAC_ALZADA': 'un mes', 'LPAC_REPOSICION': 'un mes', 'LPAC_DIAS': 'hábiles, excluyéndose', 'LECRIM_REFORMA': 'tres días', 'LECRIM_APELACION': 'cinco días'}
UNIT = {'DIAS_HABILES': 'días hábiles', 'MESES': 'meses de fecha a fecha', 'DIAS_NATURALES': 'días naturales'}
out = []
rx = r"null, '([A-Z_]+)', '([^']*)', '([A-Z]+)', (\d+), '([A-Z_]+)', (true|false), (true|false), (true|false), (true|false), '([^']*)', '[^']*', (null|'[^']*'), '([\d-]+)'"
for m in re.finditer(rx, (mig / 'V4__legal_reference.sql').read_text(encoding='utf-8')):
    code, name, order, n, unit, aug, xmas, week, grace, basis, notes, day = m.groups()
    main = laws[prov[code][0]]
    quote = next(s for p in main['text'].split('\n')[1:] for s in re.split(r'(?<=[.;]) (?=[A-ZÁÉÍÓÚÑ])', p) if KEY[code] in s)
    skip = [t for t, on in (('sábados, domingos y festivos', week), ('agosto', aug), ('24 de diciembre a 6 de enero', xmas)) if on == 'true']
    out.append(f"### {name}\n\n| | |\n|---|---|\n| Código | `{code}` |\n| Orden | {order.capitalize()} |\n| Duración | {n} {UNIT[unit]} |\n| No cuenta | {', '.join(skip) or 'nada: cuentan todos los días'} |\n| Día de gracia (15:00) | {'sí, LEC 135.5' if grace == 'true' else 'no'} |\n| Fundamento | {basis} |\n"
               f"| Redacción vigente | " + '; '.join(f"[{k}]({laws[k]['url']}) desde {laws[k]['validFrom']}" for k in prov[code]) + f" |\n| Consultada | {main and day} |\n| Excepciones y límites | {notes.strip(chr(39)) if notes != 'null' else 'Sin excepciones programadas'} |\n\n> {quote}\n> ({prov[code][0].replace(' ', ', artículo ')}, texto consolidado del BOE)\n")
doc = root / 'docs/LEGAL_COMPLIANCE_REPORT.md'
s = doc.read_text(encoding='utf-8')
doc.write_text(re.sub(r'(<!-- reglas -->\n).*?(<!-- fin -->)', lambda m: m[1] + '\n'.join(out) + m[2], s, flags=re.S), encoding='utf-8', newline='\n')
print(len(out), 'reglas')

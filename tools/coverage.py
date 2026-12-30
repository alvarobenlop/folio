"""Resume target/site/jacoco/jacoco.csv: total, por paquete y clases críticas."""
import csv, collections, pathlib
rows = list(csv.DictReader(open(pathlib.Path(__file__).parents[1] / 'backend/target/site/jacoco/jacoco.csv', encoding='utf-8')))
CRITICAL = ['DeadlineCalculator', 'Money', 'InvoiceService', 'BillingService', 'RetainerService', 'ConflictService', 'Anonymizer', 'SessionFilter', 'AuthService', 'Access', 'TenantRunner', 'TenantContext', 'DocumentService', 'FileInspector', 'McpController', 'AiActions', 'Permissions', 'VeriFactu', 'Totp', 'Crypto', 'PersonalTokens', 'RateLimiter']
def pct(rs, k):
    m = sum(int(r[k + '_MISSED']) for r in rs); c = sum(int(r[k + '_COVERED']) for r in rs)
    return f'{100 * c / (m + c):5.1f} %' if m + c else '   -   '
def line(name, rs): print(f"{name:<32} líneas {pct(rs, 'LINE')}   ramas {pct(rs, 'BRANCH')}")
line('TOTAL', rows)
by = collections.defaultdict(list)
for r in rows: by[r['PACKAGE'].replace('es.folio', '') or '(raíz)'].append(r)
for k in sorted(by): line('  ' + k, by[k])
print('Clases críticas'); 
for c in CRITICAL:
    rs = [r for r in rows if r['CLASS'] == c or r['CLASS'].startswith(c + '.')]
    if rs: line('  ' + c, rs)
import sys
if '-m' in sys.argv:
    print('Más líneas sin cubrir')
    for r in sorted(rows, key=lambda r: -int(r['LINE_MISSED']))[:22]: print('  ', r['CLASS'], r['LINE_MISSED'], pct([r], 'LINE'))

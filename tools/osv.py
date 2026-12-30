"""Consulta en osv.dev los avisos conocidos de las dependencias de ejecución. Solo envía nombres y versiones públicas.
Uso: ./mvnw -q dependency:list -DincludeScope=runtime -DoutputFile=target/deps.txt && python ../tools/osv.py target/deps.txt"""
import json, re, sys, urllib.request
deps = sorted({(m[1] + ':' + m[2], m[3]) for m in re.finditer(r'^\s+([\w.\-]+):([\w.\-]+):jar(?::[\w.\-]+)?:([\w.\-]+):(?:compile|runtime)', open(sys.argv[1], encoding='utf-8', errors='replace').read(), re.M)})
req = urllib.request.Request('https://api.osv.dev/v1/querybatch', json.dumps({'queries': [{'package': {'ecosystem': 'Maven', 'name': n}, 'version': v} for n, v in deps]}).encode(), {'Content-Type': 'application/json'})
res = json.load(urllib.request.urlopen(req, timeout=40))['results']
print(len(deps), 'dependencias consultadas')
bad = [(n, v, [x['id'] for x in r['vulns']]) for (n, v), r in zip(deps, res) if r.get('vulns')]
for b in bad: print(*b)
print('Con avisos:', len(bad))

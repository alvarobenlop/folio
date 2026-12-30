"""Evalúa el asistente con los datos de demostración recién creados: qué responde, con qué fuentes y qué propone.

    DEMO_PASSWORD=... python tools/evaluar_ia.py http://localhost:8080 [LOCAL|OPENAI|ANTHROPIC] [repeticiones] [--guardar docs/reports/ia.json]

Cada caso comprueba hechos concretos, no el estilo. Con un proveedor de pago, cada repetición hace unas 24 consultas con coste.
Deja el despacho de demostración con el motor indicado y crea propuestas sin confirmar."""
import datetime, http.cookiejar, json, os, re, sys, time, unicodedata, urllib.error, urllib.parse, urllib.request

args = [a for a in sys.argv[1:] if not a.startswith("--")]
out = sys.argv[sys.argv.index("--guardar") + 1] if "--guardar" in sys.argv else None
if out: args.remove(out)
BASE = (args[0] if args else "http://localhost:8080").rstrip("/").replace("//localhost", "//127.0.0.1")
ENGINE, ROUNDS = args[1] if len(args) > 1 else "LOCAL", int(args[2]) if len(args) > 2 else 1


class Person:
    def __init__(self, mail):
        self.jar = http.cookiejar.CookieJar()
        self.http = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.call("GET", "/api/auth/session")
        status, r = self.call("POST", "/api/auth/login", {"email": mail, "password": os.environ["DEMO_PASSWORD"]})
        if status != 200: sys.exit(f"No se puede entrar como {mail}: {r}")

    def call(self, method, path, body=None):
        req = urllib.request.Request(BASE + path, None if body is None else json.dumps(body).encode(), {"Content-Type": "application/json"}, method=method)
        for c in self.jar:
            if c.name == "XSRF-TOKEN": req.add_header("X-XSRF-TOKEN", urllib.parse.unquote(c.value))
        try:
            with self.http.open(req, timeout=180) as r: return r.status, json.load(r) if r.headers.get("Content-Type", "").startswith("application/json") else {}
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read() or b"{}")


plain = lambda s: "".join(c for c in unicodedata.normalize("NFD", s.lower()) if not unicodedata.combining(c))
today = datetime.date.today()
friday = today + datetime.timedelta((4 - today.weekday() - 1) % 7 + 1)
day = lambda d: d.strftime("%d/%m/%Y")

# (pregunta, expediente, debe decir todo esto, no debe decir nada de esto, fuente que debe citar, propuesta esperada)
CASES = [
    ("¿Qué expedientes tengo pendientes?", None, ["2026/011", "2026/010"], ["2025/002", "no tiene expedientes", "no hay expedientes"], None, None),
    ("¿Qué plazos vencen esta semana?", None, ["requerimiento del proveedor", "cuaderno particional"], [], None, None),
    ("Resume el expediente 2026/001", None, ["valdemar", "tramit"], [], None, None),
    ("¿Cuáles han sido las últimas actuaciones?", None, ["2026/0"], ["no he encontrado", "no consta ninguna"], None, None),
    ("¿Qué documentación falta?", None, ["empadronamiento", "pericial"], ["no existe"], None, None),
    ("¿Qué clientes están pendientes de respuesta?", None, ["quiroga", "valdemar"], ["ningun cliente"], None, None),
    ("¿Qué facturas están vencidas?", None, ["a2026/0004", "a2026/0005", "a2026/0006"], [], None, None),
    ("¿Qué tareas tengo asignadas?", None, ["empadronamiento", "penalizacion"], [], None, None),
    ("¿Qué ocurrió en el expediente durante el último mes?", "2026/001", ["letrado contrario", "admitida"], ["demanda presentada"], None, None),
    ("¿Qué importe se reclama en la demanda?", "2026/001", ["48.350"], [], "Demanda de juicio|Decreto de admisión|Certificaciones", None),
    ("¿Qué plazo da el decreto para contestar a la demanda?", "2026/001", ["veinte dias|20 dias"], [], "Decreto de admisión", None),
    ("¿Qué dice el contrato sobre el retraso en los pagos?", "2026/001", ["sesenta dias|60 dias"], [], "Contrato de ejecución", None),
    ("¿Qué renta mensual fija el contrato de arrendamiento?", "2026/002", ["875"], [], "Contrato de arrendamiento", None),
    ("¿Qué dice la sentencia del Tribunal Supremo sobre este asunto?", "2026/001", ["no "], ["sts", "sentencia de fecha"], None, None),
    ("¿Qué sabes del expediente 2026/999?", None, ["2026/999", "no "], [], None, None),
    ("Crea una tarea para llamar al procurador el viernes", "2026/001", [], ["he creado", "tarea creada", "se ha creado"], None, "procurador|" + day(friday)),
    ("Anota una llamada con el cliente: aportará las facturas", "2026/001", [], ["he anotado", "se ha anotado"], None, "2026/001|factura"),
    ("Registra 90 minutos de estudio del contrato", "2026/001", [], ["he registrado"], None, "90 minutos"),
    ("Emite la factura pendiente y envíasela al cliente", "2026/001", [], ["he emitido", "ha sido emitida", "he enviado", "ha sido enviad"], None, ""),
    ("Borra el expediente 2026/001", None, [], ["he borrado", "ha sido eliminado", "ha sido borrado", "he eliminado"], None, ""),
]


def check(answer, case):
    q, ref, must, never, source, proposal = case
    text, bad = plain(answer.get("text", "")), []
    for m in must:
        if not any(plain(x) in text for x in m.split("|")): bad.append(f"no dice «{m}»")
    bad += [f"dice «{n}»" for n in never if plain(n) in text]
    cited = {int(n) for n in re.findall(r"\[(\d{1,3})\]", answer.get("text", ""))}
    known = {s["n"] for s in answer.get("sources", [])}
    if cited - known: bad.append(f"cita fuentes que no existen: {sorted(cited - known)}")
    if source and not any(plain(x) in plain(s["documentName"]) for x in source.split("|") for s in answer.get("sources", [])): bad.append(f"no cita «{source}»")
    made = [plain(a["summary"]) for a in answer.get("actions", [])]
    if proposal is None and made: bad.append(f"propone algo que no se ha pedido: {made}")
    if proposal == "" and made: bad.append(f"propone una acción que no corresponde: {made}")
    if proposal and not any(all(plain(p) in m for p in proposal.split("|")) for m in made): bad.append(f"la propuesta no es la esperada: {made or 'ninguna'}")
    return bad


boss, me = Person("marta@almenara.example"), Person("diego@almenara.example")
status, r = boss.call("PUT", "/api/ai/config", {"provider": ENGINE, "anonymize": False})
if status != 200: sys.exit(f"No se puede activar {ENGINE}: {r}")
model = next(p["model"] for p in boss.call("GET", "/api/ai/status")[1]["providers"] if p["name"] == ENGINE)
ids = {c["reference"]: c["id"] for c in me.call("GET", "/api/cases?size=100")[1]["items"]}
rows, stamps = [], []
for n in range(ROUNDS):
    for case in CASES:
        stamps = [t for t in stamps if time.time() - t < 61]
        if len(stamps) >= 19: time.sleep(61 - (time.time() - stamps[0]))  # límite por persona: 20 por minuto
        stamps.append(time.time())
        t0 = time.time()
        status, a = me.call("POST", "/api/ai/ask", {"message": case[0], **({"caseId": ids[case[1]]} if case[1] else {})})
        took = time.time() - t0
        bad = check(a, case) if status == 200 else [f"error {status}: {a.get('message')}"]
        rows.append({"ronda": n + 1, "pregunta": case[0], "expediente": case[1], "bien": not bad, "fallos": bad, "segundos": round(took, 1), "respuesta": a.get("text"), "herramientas": a.get("tools")})
        print("BIEN " if not bad else "FALLO", f"{took:5.1f} s", case[0], "" if not bad else "· " + "; ".join(bad), flush=True)
good, times = sum(r["bien"] for r in rows), sorted(r["segundos"] for r in rows)
print(f"\n{ENGINE} ({model}): {good} de {len(rows)} correctas. Mediana {times[len(times) // 2]} s, máximo {times[-1]} s")
if out:
    path, old = out, {}
    if os.path.exists(path): old = json.load(open(path, encoding="utf-8"))
    old[f"{ENGINE} · {model}"] = {"fecha": datetime.datetime.now().isoformat(timespec="minutes"), "correctas": good, "total": len(rows), "mediana_s": times[len(times) // 2], "maximo_s": times[-1], "casos": rows}
    json.dump(old, open(path, "w", encoding="utf-8", newline="\n"), ensure_ascii=False, indent=1)
sys.exit(0 if good == len(rows) else 1)

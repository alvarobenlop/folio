"""Prueba de humo contra una instalación con datos de demostración. Solo usa la biblioteca estándar.

    DEMO_PASSWORD=... python tools/smoke.py http://localhost:8080 [--solo-leer REFERENCIA]

Crea un cliente, un expediente y un documento, e imprime la referencia del expediente. Con --solo-leer comprueba,
tras reiniciar o restaurar, que ese expediente y su documento siguen ahí e idénticos.
"""
import concurrent.futures as cf, hashlib, http.cookiejar, json, os, random, string, sys, time, urllib.error, urllib.parse, urllib.request, uuid

BASE = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://localhost:8080"
# El contenedor solo publica en 127.0.0.1. Con «localhost», Python prueba antes ::1 y en Windows pierde dos segundos por petición.
BASE = BASE.replace("//localhost", "//127.0.0.1")
KEEP = sys.argv[3] if len(sys.argv) > 3 and sys.argv[2] == "--solo-leer" else None
failed = 0


class Person:
    def __init__(self, mail=None):
        self.jar = http.cookiejar.CookieJar()
        self.http = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.call("GET", "/api/auth/session")
        self.status = self.call("POST", "/api/auth/login", {"email": mail, "password": os.environ["DEMO_PASSWORD"]})[0] if mail else None

    def call(self, method, path, body=None, raw=None, kind="application/json"):
        data = raw if raw is not None else json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(BASE + path, data, method=method)
        if data is not None:
            req.add_header("Content-Type", kind)
        for c in self.jar:
            if c.name == "XSRF-TOKEN":
                req.add_header("X-XSRF-TOKEN", urllib.parse.unquote(c.value))
        try:
            with self.http.open(req, timeout=30) as r:
                status, content = r.status, r.read()
        except urllib.error.HTTPError as e:
            status, content = e.code, e.read()
        try:
            return status, json.loads(content)
        except ValueError:
            return status, content

    def upload(self, name, content, meta):
        b = uuid.uuid4().hex
        head = f'--{b}\r\nContent-Disposition: form-data; name="meta"\r\nContent-Type: application/json\r\n\r\n{json.dumps(meta)}\r\n--{b}\r\nContent-Disposition: form-data; name="file"; filename="{name}"\r\nContent-Type: text/plain\r\n\r\n'
        return self.call("POST", "/api/documents", raw=head.encode() + content + f"\r\n--{b}--\r\n".encode(), kind=f"multipart/form-data; boundary={b}")


def check(name, good, detail=""):
    global failed
    failed += not good
    print("OK   " if good else "FALLO", name, "·", detail)


def text(ref):
    return f"Contrato de prueba {ref}. La cláusula penal asciende a 1.200 euros por cada mes de retraso.\n".encode()


def document(p, case, ref):
    d = p.call("GET", f"/api/documents?caseId={case}")[1]["items"]
    if not d:
        return check("documento presente", False, "no está")
    link = p.call("POST", f"/api/documents/{d[0]['id']}/link", {"versionNo": 1, "inline": False})[1]
    got = p.call("GET", link["url"])[1]
    check("documento descargado idéntico", isinstance(got, bytes) and hashlib.sha256(got).digest() == hashlib.sha256(text(ref)).digest(), f"{len(got)} bytes")


t0 = time.time()
status, page = Person().call("GET", "/")
check("la interfaz carga", status == 200 and b"<div id=" in page, status)
check("sin sesión no hay datos", Person().call("GET", "/api/cases")[0] == 401, 401)
marta = Person("marta@almenara.example")
check("inicio de sesión", marta.status == 200, marta.status)
if marta.status != 200:
    sys.exit(1)
if KEEP:
    found = [c for c in marta.call("GET", "/api/cases?q=" + urllib.parse.quote(KEEP))[1]["items"] if c["reference"] == KEEP]
    check("el expediente sigue ahí", len(found) == 1, KEEP)
    if found:
        document(marta, found[0]["id"], KEEP)
    sys.exit(failed)

# Nombres sin parecido entre ejecuciones: con apellidos similares, la revisión de conflictos pediría una decisión.
mark = "".join(random.choices(string.ascii_lowercase, k=9))
s, client = marta.call("POST", "/api/clients", {"kind": "PERSONA_JURIDICA", "legalName": f"{mark.capitalize()} {mark[::-1].capitalize()}"})
check("alta de cliente", s == 200, s)
area = marta.call("GET", "/api/catalogs")[1]["areas"]
me = marta.call("GET", "/api/auth/session")[1]["user"]["id"]
new = lambda i: marta.call("POST", "/api/cases", {"title": f"Prueba de humo {mark} {i}", "clientId": client["id"], "areaId": area[0]["id"], "responsibleId": me})
s, case = new(0)
check("alta de expediente", s == 200, s if s == 200 else case)
ref = marta.call("GET", f"/api/cases/{case['id']}")[1]["case"]["reference"]
s, doc = marta.upload("contrato.txt", text(ref), {"name": "Contrato de prueba", "category": "CONTRATO", "caseId": case["id"]})
check("subida de documento", s == 200, s if s == 200 else doc)
eicar = b"X5O!P%@AP[4\\PZX54(P^)7CC)7}$" + b"EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*"
check("la firma de prueba EICAR se rechaza", marta.upload("eicar.txt", eicar, {"name": "x", "category": "OTRO"})[0] == 422, 422)
document(marta, case["id"], ref)
for _ in range(40):
    hits = marta.call("GET", "/api/documents?q=penal&caseId=" + case["id"])[1]["items"]
    if hits:
        break
    time.sleep(0.5)
check("búsqueda dentro del documento", len(hits) == 1, f"{len(hits)} resultado")
s, a = marta.call("POST", "/api/ai/ask", {"caseId": case["id"], "message": "¿Qué dice la cláusula penal del contrato?"})
check("asistente local con cita", s == 200 and "1.200 euros" in json.dumps(a, ensure_ascii=False), s)
nora, ines = Person("nora@almenara.example"), Person("ines@levante.example")
check("una colaboradora no gestiona usuarios", nora.call("GET", "/api/users")[0] == 403, 403)
check("otro despacho no ve el expediente", ines.call("GET", f"/api/cases/{case['id']}")[0] == 404, 404)
with cf.ThreadPoolExecutor(8) as ex:
    made = list(ex.map(new, range(1, 13)))
refs = sorted(marta.call("GET", f"/api/cases/{c['id']}")[1]["case"]["reference"] for s, c in made if s == 200)
check("doce expedientes a la vez, con número propio", len(set(refs)) == 12, f"{refs[0]} a {refs[-1]}" if refs else "ninguno")
marta.call("POST", "/api/auth/logout", {})
check("cerrar sesión la invalida", marta.call("GET", "/api/cases")[0] == 401, 401)
print(f"{'TODO CORRECTO' if not failed else f'{failed} FALLOS'} en {time.time() - t0:.1f} s · referencia {ref}")
sys.exit(1 if failed else 0)

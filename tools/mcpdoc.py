"""Genera docs/MCP.md con las herramientas reales del servidor y su esquema.   DEMO_PASSWORD=... python tools/mcpdoc.py http://localhost:8080
Crea una conexión, lee la lista por el propio protocolo MCP y la revoca."""
import http.cookiejar, json, os, pathlib, sys, urllib.parse, urllib.request
BASE = (sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080").rstrip("/").replace("//localhost", "//127.0.0.1")
jar = http.cookiejar.CookieJar(); web = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
def call(method, path, body=None, token=None):
    r = urllib.request.Request(BASE + path, None if body is None else json.dumps(body).encode(), {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"}, method=method)
    if token: r.add_header("Authorization", "Bearer " + token)
    for c in jar:
        if c.name == "XSRF-TOKEN" and not token: r.add_header("X-XSRF-TOKEN", urllib.parse.unquote(c.value))
    with (urllib.request.urlopen(r) if token else web.open(r)) as x: return json.loads(x.read() or b"{}")
call("GET", "/api/auth/session"); call("POST", "/api/auth/login", {"email": "marta@almenara.example", "password": os.environ["DEMO_PASSWORD"]}); call("GET", "/api/auth/session")
c = call("POST", "/api/mcp-connections", {"name": "Documentación", "canWrite": True, "days": 1})
try: tools = call("POST", "/mcp", {"jsonrpc": "2.0", "id": 1, "method": "tools/list"}, c["token"])["result"]["tools"]
finally: call("DELETE", f"/api/mcp-connections/{c['id']}")
def table(t):
    p, req = t["inputSchema"]["properties"], t["inputSchema"].get("required", [])
    if not p: return "Sin argumentos.\n"
    return "| Argumento | Tipo | Obligatorio | Descripción |\n|---|---|---|---|\n" + "".join(f"| `{n}` | {v['type']} | {'Sí' if n in req else 'No'} | {v['description']}{'. Valores: ' + ', '.join(f'`{o}`' for o in v['enum']) if 'enum' in v else ''} |\n" for n, v in p.items())
def group(write): return "\n".join(f"### `{t['name']}`\n\n{t['description']}\n\n{table(t)}" for t in tools if t["annotations"]["readOnlyHint"] != write)
n = sum(t["annotations"]["readOnlyHint"] for t in tools)
pathlib.Path(__file__).parents[1].joinpath("docs/MCP.md").write_text(f"""# Herramientas MCP

Generado con `python tools/mcpdoc.py` a partir de lo que devuelve el servidor en `tools/list`. Cómo conectarse y qué seguridad tiene: [AI.md](AI.md#servidor-mcp).

- **Dirección:** `POST /mcp`, JSON-RPC 2.0, con `Authorization: Bearer <token>`.
- **Token:** lo crea cada persona en Asistente › Conexiones MCP. Hereda sus permisos, caduca, y se puede renovar o revocar.
- **Escritura:** nunca es directa. Deja una propuesta que la persona confirma en Folio. Una conexión de solo lectura no ve esas herramientas.
- **Un argumento que no esté en su tabla se rechaza**, igual que un valor fuera de la lista.

La lista de cada persona depende de su papel: aquí figura la de un administrador.

## Consulta ({n})

{group(False)}
## Propuesta ({len(tools) - n})

{group(True)}""", encoding="utf-8", newline="\n")
print(n, "de consulta y", len(tools) - n, "de propuesta")

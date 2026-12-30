/**
 * Contrato entre la API y el frontend: pide a la aplicación en marcha cada ruta que lee la interfaz y deja que TypeScript
 * compruebe que el JSON real encaja con el tipo declarado (campos ausentes, nulos no previstos o tipos distintos).
 *   npm run contract        (con backend/dev.sh en marcha y los datos de demostración)
 */
import { spawnSync } from 'node:child_process'
import { readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { request } from '@playwright/test'

const BASE = process.env.BASE_URL ?? 'http://localhost:8080'
const PASSWORD = process.env.DEMO_PASSWORD ?? /PASSWORD = process\.env\.DEMO_PASSWORD \?\? '([^']+)'/.exec(readFileSync('e2e/support.ts', 'utf8'))[1]
async function session(email) {
  const r = await request.newContext({ baseURL: BASE })
  await r.get('/api/auth/session')
  const csrf = decodeURIComponent((await r.storageState()).cookies.find((c) => c.name === 'XSRF-TOKEN').value)
  const l = await r.post('/api/auth/login', { data: { email, password: PASSWORD }, headers: { 'X-XSRF-TOKEN': csrf } })
  if (!l.ok()) throw new Error(`Acceso de ${email}: ${l.status()}`)
  return r
}
const staff = await session('marta@almenara.example')
const portal = await session('cliente@valdemar.example')
const json = async (r, p) => { const x = await r.get(p); return x.ok() ? x.json() : null }
const first = async (p) => { const j = await json(staff, p); return (j?.items ?? j ?? [])[0]?.id }
const day = new Date().toISOString().slice(0, 10)
const year = day.slice(0, 4)
const ids = {
  caseId: await first('/api/cases?q=a'), clientId: await first('/api/clients'), invoiceId: await first('/api/invoices'), budgetId: await first('/api/budgets'), documentId: await first('/api/documents'), taskId: await first('/api/tasks'),
  ruleId: await first('/api/deadline-rules'), conversationId: await first('/api/ai/conversations'), threadId: await first('/api/threads'), portalCase: (await json(portal, '/api/portal/home'))?.cases?.[0]?.id,
  noticeId: await first('/api/notices'), conflictId: await first('/api/conflicts'), importId: await first('/api/imports'), retainer: (await json(staff, '/api/retainers'))?.[0], leadId: await first('/api/leads'), portalThread: (await json(portal, '/api/portal/threads'))?.[0]?.id,
}

/** Fin del grupo que empieza en s[i] («<» o «(»). */
function close(s, i) {
  const pair = { '<': '>', '(': ')', '{': '}', '[': ']' }
  const stack = []
  for (let q = ''; i < s.length; i++) {
    const c = s[i]
    if (q) { if (c === '\\') i++; else if (c === q) q = ''; continue }
    if (c === "'" || c === '"' || c === '`') { q = c; continue }
    if (c === '=' && s[i + 1] === '>') { i++; continue }
    if (pair[c] && !(c === '<' && stack.at(-1) === ')')) stack.push(pair[c])
    else if (c === stack.at(-1)) { stack.pop(); if (!stack.length) return i }
  }
  throw new Error('Paréntesis sin cerrar')
}
const qs = (o) => { const p = new URLSearchParams(); for (const [k, v] of Object.entries(o)) if (v !== undefined && v !== null && v !== '') p.set(k, String(v)); return p.size ? '?' + p : '' }

/** Los nombres que usa cada archivo dentro de sus rutas. */
function scope(file) {
  const id = { 'CaseDetail.tsx': ids.caseId, 'Clients.tsx': ids.clientId, 'Invoices.tsx': ids.invoiceId, 'Billing.tsx': ids.budgetId, 'Documents.tsx': ids.documentId, 'Tasks.tsx': ids.taskId, 'Comms.tsx': ids.threadId, 'Assistant.tsx': ids.conversationId, 'Portal.tsx': ids.portalCase, 'Deadlines.tsx': ids.noticeId, 'quick.tsx': ids.conflictId, 'Data.tsx': ids.importId }[file]
  const known = {
    id, caseId: ids.caseId, clientId: ids.clientId, c: { id: ids.caseId }, rule: { id: ids.ruleId }, d: { id: ids.documentId, case: { id: ids.caseId } }, task: { id: ids.taskId }, show: true, can: () => true, qs, query: (o = {}) => qs(o), isoDay: () => day, year, from: day.slice(0, 8) + '01', to: day,
    lead: { id: ids.leadId }, r: ids.retainer, filter: '', reading: false, board: false, open: true, late: 'valdemar', base: '/api/notifications', reload: 0,
    status: '', type: '', kind: file === 'Reports.tsx' ? 'economica' : '', tab: file === 'Documents.tsx' ? 'texto' : '', q: '', page: 0, values: { caseId: ids.caseId }, encodeURIComponent, String, Number, addDays: (x) => x, undefined,
  }
  return new Proxy(known, { has: () => true, get: (t, k) => (k === Symbol.unscopables ? undefined : k in t ? t[k] : (() => { throw new Error(`«${String(k)}» sin valor de ejemplo`) })()) })
}

const temp = []
const skipped = []
let checks = 0
for (const dir of ['src/pages', 'src']) for (const file of readdirSync(dir).filter((f) => f.endsWith('.tsx') && !f.startsWith('_contrato'))) {
  const src = readFileSync(`${dir}/${file}`, 'utf8')
  let extra = ''
  for (let i = src.indexOf('useApi<'); i >= 0; i = src.indexOf('useApi<', i + 1)) {
    const t = close(src, i + 6)
    const type = src.slice(i + 7, t)
    const args = src.slice(t + 2, close(src, t + 1))
    let path
    try { path = new Function('ctx', `with (ctx) { return [${args}][0] }`)(scope(file)) } catch (e) { skipped.push(`${file}: ${args.slice(0, 90)} (${e.message})`); continue }
    if (!path) { skipped.push(`${file}: ${args.slice(0, 90)} (sin ruta)`); continue }
    if (path === '/api/portal/threads/' + ids.portalCase) path = '/api/portal/threads/' + ids.portalThread
    const r = await (path.startsWith('/api/portal/') ? portal : staff).get(path)
    if (!r.ok()) { skipped.push(`${file}: ${path} → ${r.status()}`); continue }
    checks++
    extra += `\n// ${path}\nconst _dato${checks} = ${JSON.stringify(await r.json()).replace(/^\[\]$/, '[] as never[]')}\nexport const _tipo${checks}: ${type} = _dato${checks}\n`
  }
  if (extra) { const out = `${dir}/_contrato_${file}`; writeFileSync(out, src + '\n' + extra); temp.push(out) }
}
const tsc = spawnSync(process.execPath, ['node_modules/typescript/bin/tsc', '--noEmit', '-p', 'tsconfig.json'], { encoding: 'utf8' })
const problems = (tsc.stdout + tsc.stderr).trim()
if (problems) {
  console.log(problems.split('\n').filter((l) => !/^\s{4,}/.test(l)).join('\n').slice(0, 9000))
  for (const f of temp) for (const m of problems.matchAll(new RegExp(f.replaceAll('/', '[\\\\/]') + '\\((\\d+)', 'g'))) console.log('  ↳', f, readFileSync(f, 'utf8').split('\n').slice(0, +m[1]).findLast((l) => l.startsWith('// /')))
}
for (const f of temp) rmSync(f)
console.log(`${checks} respuestas comprobadas contra su tipo; ${skipped.length} sin comprobar`)
skipped.forEach((s) => console.log('  -', s))
await staff.dispose(); await portal.dispose()
process.exit(problems ? 1 : 0)

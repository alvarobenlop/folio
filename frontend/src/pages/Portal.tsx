import { useState } from 'react'
import { Link, Route, Routes, useNavigate, useParams } from 'react-router'
import { download, post, upload } from '../lib/api'
import { bytes, date, dateTime, money } from '../lib/format'
import { useAct, useApi, useFilters } from '../lib/hooks'
import { ACTIVITY_ALL, APPOINTMENT, BUDGET, DOC, INVOICE, LETTER } from '../lib/labels'
import { useAuth, useSession } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Due, Empty, Facts, Load, Menu, Notice, PageHead, Panel, Ref, Table, Tabs } from '../ui'
import { Form, FormModal, type Values } from '../ui/form'
import { Bells } from '../Shell'
import { Preview } from './Preview'
import { Account } from './Settings'

type Row = Values & { id: string }
type Home = { client: string; firm: Values; cases: Row[]; appointments: Row[]; news: Row[]; documents: Row[]; pendingBudgets: number; pendingLetters: number; unpaidInvoices: number }

export function Portal() {
  const s = useSession()
  const { refresh } = useAuth()
  const go = useNavigate()
  return (
    <div className="portal">
      <a href="#contenido" className="skip">Ir al contenido</a>
      <header className="top"><Link to="/portal" className="brand"><img src="/favicon.svg" alt="" />{s.organization.name}</Link><span style={{ marginRight: 'auto' }} /><Bells base="/api/portal/notifications" /><Menu label={'Cuenta de ' + s.user.name} items={[{ text: 'Mi cuenta', run: () => go('/portal/cuenta') }, { text: 'Cerrar sesión', run: async () => { await post('/api/auth/logout').catch(() => {}); go('/'); refresh() } }]}>{s.user.name.split(' ')[0]}</Menu></header>
      <main id="contenido">
        <Tabs label="Portal" items={[['/portal', 'Inicio'], ['/portal/documentos', 'Documentos'], ['/portal/economia', 'Presupuestos y facturas'], ['/portal/mensajes', 'Mensajes']]} />
        <Routes>
          <Route index element={<HomePage />} /><Route path="expedientes/:id" element={<Case />} /><Route path="documentos" element={<Docs />} /><Route path="economia" element={<Economy />} /><Route path="mensajes" element={<Messages />} /><Route path="cuenta" element={<Account />} />
          <Route path="*" element={<Empty title="Esta página no existe" action={<Link to="/portal">Volver al inicio</Link>} />} />
        </Routes>
      </main>
    </div>
  )
}

const News = ({ rows, inCase }: { rows: Row[]; inCase?: boolean }) => rows.length === 0 ? <p className="muted">Sin novedades por ahora.</p> : <ol className="timeline">{rows.map((n) => <li key={n.id}><time dateTime={n.occurredAt}>{date(n.occurredAt)}</time><div><strong>{n.title}</strong>{n.description && <p className="prose">{n.description}</p>}<small className="muted">{ACTIVITY_ALL[n.type]}{!inCase && <>, <Link to={'/portal/expedientes/' + n.caseId}>{n.caseReference}</Link></>}</small></div><span /></li>)}</ol>

function HomePage() {
  const s = useSession()
  const q = useApi<Home>('/api/portal/home')
  return (
    <Load q={q}>{(h) => <>
      <PageHead title={`Hola, ${s.user.name.split(' ')[0]}`} note={h.client} />
      <div className="stack">
        {h.pendingBudgets > 0 && <Notice tone="amber">Tiene un presupuesto pendiente de decidir. <Link to="/portal/economia">Revisarlo</Link></Notice>}
        {h.pendingLetters > 0 && <Notice tone="amber">Tiene un documento pendiente de aceptar. <Link to="/portal/economia">Leerlo</Link></Notice>}
        {h.unpaidInvoices > 0 && <Notice>{h.unpaidInvoices === 1 ? 'Tiene 1 factura pendiente de pago.' : `Tiene ${h.unpaidInvoices} facturas pendientes de pago.`} <Link to="/portal/economia">Ver facturas</Link></Notice>}
      </div>
      <div className="cols main" style={{ marginTop: 18 }}>
        <div className="stack wide">
          <Panel title="Sus asuntos">{h.cases.length === 0 ? <p className="muted">Su despacho todavía no ha publicado ningún asunto aquí.</p> : <ul className="items">{h.cases.map((c) => <li key={c.id}><div><Link to={'/portal/expedientes/' + c.id}>{c.title}</Link><small>{c.areaName}. Lo lleva {c.lawyerName}</small></div><div className="row"><Badge tone="blue">{c.status}</Badge><Ref color={c.areaColor}>{c.reference}</Ref></div></li>)}</ul>}</Panel>
          <Panel title="Novedades"><News rows={h.news} /></Panel>
        </div>
        <div className="stack wide">
          <Panel title="Próximas citas">{h.appointments.length === 0 ? <p className="muted">Sin citas previstas.</p> : <ul className="items">{h.appointments.map((a) => <li key={a.id}><div><strong>{dateTime(a.startsAt)}</strong><br />{a.title}<small>{APPOINTMENT[a.type]}{a.location && `, ${a.location}`}</small></div></li>)}</ul>}</Panel>
          <Panel title="Documentos recientes" actions={<Link to="/portal/documentos">Ver todos</Link>}><DocList rows={h.documents} /></Panel>
          <Panel title="Su despacho"><Facts items={[['Teléfono', h.firm.phone && <a href={'tel:' + h.firm.phone}>{h.firm.phone}</a>], ['Correo', h.firm.email && <a href={'mailto:' + h.firm.email}>{h.firm.email}</a>], ['Dirección', [h.firm.address, h.firm.city].filter(Boolean).join(', ')]]} /></Panel>
        </div>
      </div>
    </>}</Load>
  )
}

function DocList({ rows }: { rows: Row[] }) {
  const [open, setOpen] = useState<Row | null>(null)
  const { run } = useAct()
  const get = async (d: Row) => { const r = await run(() => post<{ url: string }>(`/api/portal/documents/${d.id}/link`, { inline: false })); if (r) run(() => download(r.url)) }
  return <>
    {rows.length === 0 ? <p className="muted">Sin documentos compartidos.</p> : <ul className="items">{rows.map((d) => <li key={d.id}><div><button className="link" onClick={() => setOpen(d)}>{d.name}</button><small>{DOC[d.category]}, {bytes(d.sizeBytes)}, {date(d.sharedAt)}{d.caseReference && `, ${d.caseReference}`}{d.source === 'PORTAL' && '. Lo envió usted'}</small></div><Button small onClick={() => get(d)}>Descargar</Button></li>)}</ul>}
    {open && <Dialog title={open.name} size="lg" onClose={() => setOpen(null)}><Preview id={open.id} mime={open.mime} base="/api/portal/documents/" /><footer><Button kind="primary" onClick={() => get(open)}>Descargar</Button></footer></Dialog>}
  </>
}

function UploadForm({ caseId, onClose }: { caseId?: string; onClose: () => void }) {
  const cases = useApi<Home>('/api/portal/home').data?.cases ?? []
  return <FormModal title="Enviar documentos" size="sm" initial={{ caseId }} fields={[{ name: 'files', label: 'Archivos', type: 'files', required: true, accept: '.pdf,.docx,.xlsx,.csv,.txt,.jpg,.jpeg,.png' }, { name: 'caseId', label: 'Asunto', type: 'select', options: cases.map((c) => [c.id, `${c.reference} ${c.title}`]) }]} submit="Enviar al despacho" done="Documentos enviados" onClose={onClose} onSubmit={async (v) => { for (const f of v.files as File[]) await upload('/api/portal/documents', { file: f, caseId: v.caseId }) }} />
}

function Case() {
  const { id } = useParams()
  const q = useApi<{ case: Row; news: Row[]; documents: Row[] }>('/api/portal/cases/' + id)
  const [mode, setMode] = useState('')
  return (
    <Load q={q}>{({ case: c, news, documents }) => <>
      <section className="cover" style={{ ['--area' as string]: c.areaColor }}><PageHead title={c.title} back={['/portal', 'Inicio']} note={<Ref color={c.areaColor}>{c.reference}</Ref>}><Button onClick={() => setMode('up')}>Enviar documentos</Button><Button kind="primary" onClick={() => setMode('msg')}>Escribir al despacho</Button></PageHead><div className="cover-meta"><Badge tone="blue">{c.status}</Badge><span><span>Lo lleva</span>{c.lawyerName}</span>{c.court && <span><span>Órgano</span>{c.court}</span>}{c.courtNumber && <span><span>Autos</span>{c.courtNumber}</span>}</div></section>
      <div className="cols main"><Panel title="Novedades"><News rows={news} inCase /></Panel><Panel title="Documentos"><DocList rows={documents} /></Panel></div>
      {mode === 'up' && <UploadForm caseId={id} onClose={() => setMode('')} />}{mode === 'msg' && <NewMessage caseId={id} subject={c.title} onClose={() => setMode('')} />}
    </>}</Load>
  )
}

function Docs() {
  const q = useApi<Row[]>('/api/portal/documents')
  const [up, setUp] = useState(false)
  return <><PageHead title="Documentos"><Button kind="primary" onClick={() => setUp(true)}>Enviar documentos</Button></PageHead><Panel><Load q={q}>{(l) => <DocList rows={l} />}</Load></Panel>{up && <UploadForm onClose={() => setUp(false)} />}</>
}

function Economy() {
  const s = useSession()
  const q = useApi<{ budgets: Row[]; letters: Row[]; invoices: Row[] }>('/api/portal/economy')
  const { run } = useAct()
  const [decide, setDecide] = useState<{ b: Row; accept: boolean } | null>(null)
  const [letter, setLetter] = useState<Row | null>(null)
  const pdf = (path: string) => run(() => download(path))
  return (
    <>
      <PageHead title="Presupuestos y facturas" />
      <Load q={q}>{(e) => <div className="stack wide">
        {e.letters.length > 0 && <Panel title="Hojas de encargo"><ul className="items">{e.letters.map((l) => <li key={l.id}><div><button className="link" onClick={() => setLetter(l)}>{l.title}</button><small>{l.signedAt && `${l.signerName}, ${dateTime(l.signedAt)}`}</small></div><Badge code={l.status}>{LETTER[l.status]}</Badge></li>)}</ul></Panel>}
        <Panel title="Presupuestos" flush>{e.budgets.length === 0 ? <Empty title="Sin presupuestos" /> : <Table rows={e.budgets} caption="Presupuestos" columns={[{ key: 'title', label: 'Presupuesto', wide: true, render: (b) => <>{b.title}<small>{b.number}, {date(b.issueDate)}</small></> }, { key: 'total', label: 'Total', num: true, render: (b) => money(b.total) }, { key: 'status', label: 'Estado', render: (b) => <Badge code={b.status}>{b.status === 'ENVIADO' ? (b.expired ? 'Caducado' : 'Pendiente de su decisión') : BUDGET[b.status]}</Badge> }, { key: 'x', label: '', render: (b) => <div className="row">{b.status === 'ENVIADO' && !b.expired && <><Button small kind="primary" onClick={() => setDecide({ b, accept: true })}>Aceptar</Button><Button small onClick={() => setDecide({ b, accept: false })}>Rechazar</Button></>}<Button small onClick={() => pdf(`/api/portal/budgets/${b.id}/pdf`)}>PDF</Button></div> }]} />}</Panel>
        <Panel title="Facturas" flush>{e.invoices.length === 0 ? <Empty title="Sin facturas" /> : <Table rows={e.invoices} caption="Facturas" columns={[{ key: 'fullNumber', label: 'Factura', render: (i) => <>{i.fullNumber}<small>{date(i.issueDate)}</small></> }, { key: 'dueDate', label: 'Vence', hide: 'sm', render: (i) => <Due day={i.dueDate} done={!['EMITIDA', 'PARCIAL'].includes(i.status)} /> }, { key: 'total', label: 'Total', num: true, render: (i) => money(i.total) }, { key: 'pending', label: 'Pendiente', num: true, render: (i) => (['EMITIDA', 'PARCIAL'].includes(i.status) ? money(i.pending) : '') }, { key: 'status', label: 'Estado', render: (i) => <Badge code={i.status}>{i.status === 'EMITIDA' ? 'Pendiente' : INVOICE[i.status]}</Badge> }, { key: 'x', label: '', render: (i) => <Button small onClick={() => pdf(`/api/portal/invoices/${i.id}/pdf`)}>PDF</Button> }]} />}</Panel>
      </div>}</Load>
      {decide && <FormModal title={decide.accept ? 'Aceptar presupuesto' : 'Rechazar presupuesto'} size="sm" intro={<p>{decide.b.title}, por <strong>{money(decide.b.total)}</strong>.</p>} initial={{ name: s.user.name }} fields={[{ name: 'name', label: 'Su nombre completo', required: true }]} submit={decide.accept ? 'Aceptar presupuesto' : 'Rechazar presupuesto'} done="Respuesta enviada a su despacho" onClose={() => setDecide(null)} onSubmit={(v) => post(`/api/portal/budgets/${decide.b.id}/decision`, { accept: decide.accept, name: v.name })} />}
      {letter && <Letter l={letter} name={s.user.name} onClose={() => setLetter(null)} />}
    </>
  )
}

function Letter({ l, name, onClose }: { l: Row; name: string; onClose: () => void }) {
  const [reject, setReject] = useState(false)
  const { run } = useAct()
  const sign = (accept: boolean, n: string) => post(`/api/portal/letters/${l.id}/sign`, { accept, name: n })
  return (
    <Dialog title={l.title} size="lg" onClose={onClose}>
      <p className="prose">{l.body}</p>
      {l.status === 'PENDIENTE_FIRMA' && <><Notice>Al aceptar se guardan su nombre, la fecha y una huella del texto. Es una aceptación simple, no una firma electrónica cualificada.</Notice><Form initial={{ name }} fields={[{ name: 'name', label: 'Escriba su nombre completo para aceptar', required: true }]} submit="He leído el documento y lo acepto" extra={<Button onClick={() => setReject(true)}>No lo acepto</Button>} onSubmit={async (v) => { const ok = await run(async () => { await sign(true, v.name); return true }, 'Documento aceptado'); if (ok) onClose() }} /></>}
      {reject && <Confirm title="No aceptar el documento" action="No lo acepto" danger onClose={() => setReject(false)} onConfirm={async () => { await run(() => sign(false, name), 'Respuesta enviada'); onClose() }}><p>Su despacho recibirá el aviso y podrá prepararle otra versión.</p></Confirm>}
    </Dialog>
  )
}

function NewMessage({ caseId, subject, onClose }: { caseId?: string; subject?: string; onClose: () => void }) {
  const go = useNavigate()
  return <FormModal title="Escribir al despacho" initial={{ subject }} fields={[{ name: 'subject', label: 'Asunto', required: true, max: 200 }, { name: 'body', label: 'Mensaje', type: 'textarea', rows: 6, required: true }]} submit="Enviar mensaje" done="Mensaje enviado" onClose={onClose} onSubmit={async (v) => { const r = await post<{ id: string }>('/api/portal/messages', { ...v, caseId: caseId ?? null, threadId: null }); go('/portal/mensajes?abrir=' + r.id) }} />
}

function Messages() {
  const { values } = useFilters()
  const q = useApi<Row[]>('/api/portal/threads', { poll: 30_000 })
  const [create, setCreate] = useState(false)
  const id = values.abrir
  return (
    <>
      <PageHead title="Mensajes"><Button kind="primary" onClick={() => setCreate(true)}>Escribir al despacho</Button></PageHead>
      <Load q={q}>{(l) => l.length === 0 ? <Panel><Empty title="Sin mensajes">Escriba a su despacho cuando lo necesite. La conversación quedará guardada aquí.</Empty></Panel> : (
        <div className={`split ${id ? 'open' : ''}`}>
          <div>{l.map((t) => <Link key={t.id} to={'/portal/mensajes?abrir=' + t.id} className={`thread ${t.id === id ? 'active' : ''}`}><div className="row between"><strong>{t.subject}</strong><small className="muted">{date(t.lastMessageAt)}</small></div><p>{t.lastBody}</p>{t.caseReference && <Ref>{t.caseReference}</Ref>}</Link>)}</div>
          <div>{id ? <Talk key={id} id={id} subject={l.find((t) => t.id === id)?.subject ?? ''} /> : <Empty title="Elija una conversación" />}</div>
        </div>
      )}</Load>
      {create && <NewMessage onClose={() => setCreate(false)} />}
    </>
  )
}

function Talk({ id, subject }: { id: string; subject: string }) {
  const q = useApi<Row[]>('/api/portal/threads/' + id, { poll: 20_000 })
  const { run, busy } = useAct()
  const [text, setText] = useState('')
  return (
    <>
      <div className="talk-head"><Link to="/portal/mensajes" className="burger">Volver a la lista</Link><h2>{subject}</h2></div>
      <div className="talk" tabIndex={0} aria-label="Mensajes"><Load q={q}>{(l) => <>{l.map((m) => <div key={m.id} className={`msg ${m.direction === 'ENTRANTE' ? 'out' : ''}`}><pre>{m.body}</pre><small>{m.authorName}, {dateTime(m.sentAt)}</small></div>)}</>}</Load></div>
      <form className="compose" onSubmit={async (e) => { e.preventDefault(); const ok = await run(async () => { await post('/api/portal/messages', { threadId: id, body: text }); return true }, 'Mensaje enviado'); if (ok) setText('') }}><textarea aria-label="Su mensaje" rows={3} value={text} onChange={(e) => setText(e.target.value)} placeholder="Escriba su mensaje" /><div style={{ textAlign: 'right' }}><Button kind="primary" type="submit" busy={busy} disabled={!text.trim()}>Enviar</Button></div></form>
    </>
  )
}

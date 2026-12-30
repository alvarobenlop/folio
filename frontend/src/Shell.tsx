import { BarChart3, Bell, BriefcaseBusiness, CalendarDays, Files, Gauge, Hourglass, ListTodo, Menu as Burger, MessagesSquare, Plus, Receipt, Settings, ShieldCheck, Sparkles, Users, Workflow, type LucideIcon } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link, NavLink, useLocation, useNavigate } from 'react-router'
import { post } from './lib/api'
import { dateTime, sentence } from './lib/format'
import { useAct, useApi, useDebounced, useOutside } from './lib/hooks'
import { useAuth, useCan, useSession } from './lib/session'
import { NewAppointment, NewCase, NewClient, NewDocument, NewTask, NewTime } from './pages/quick'
import { Avatar, Button, Menu } from './ui'

type Item = [string, string, LucideIcon, string[]?]
const NAV: (Item | null)[] = [
  ['/', 'Inicio', Gauge], ['/clientes', 'Clientes', Users, ['clients.read']], ['/expedientes', 'Expedientes', BriefcaseBusiness, ['cases.read']], ['/plazos', 'Plazos procesales', Hourglass, ['deadlines.read']], ['/agenda', 'Agenda', CalendarDays, ['calendar.use']], ['/tareas', 'Tareas', ListTodo, ['tasks.use']],
  ['/documentos', 'Documentos', Files, ['documents.read']], ['/comunicaciones', 'Comunicaciones', MessagesSquare, ['communications.use']], ['/facturacion', 'Facturación', Receipt, ['billing.read', 'time.write']], ['/informes', 'Informes', BarChart3, ['reports.read']], ['/asistente', 'Asistente IA', Sparkles, ['ai.use']], null,
  ['/automatizaciones', 'Automatizaciones', Workflow, ['automations.manage']], ['/administracion', 'Administración', ShieldCheck, ['users.manage', 'imports.manage', 'trash.manage', 'audit.read']], ['/configuracion', 'Configuración', Settings],
]

export type Notices = { unread: number; items: { id: string; title: string; body: string | null; link: string | null; readAt: string | null; createdAt: string }[] }

export function Bells({ base }: { base: string }) {
  const q = useApi<Notices>(base, { poll: 60_000 })
  const [open, setOpen] = useState(false)
  const ref = useOutside(open, () => setOpen(false))
  const { run } = useAct()
  const n = q.data?.unread ?? 0
  return (
    <div className="menu" ref={ref}>
      <button className="btn quiet icon-only bell" aria-label={n ? `Avisos, ${n} sin leer` : 'Avisos'} aria-expanded={open} onClick={() => setOpen(!open)}><Bell size={19} />{n > 0 && <b aria-hidden>{n > 99 ? '99' : n}</b>}</button>
      {open && (
        <div className="pop">
          <header><h2>Avisos</h2>{n > 0 && <button className="link" onClick={() => run(() => post(base + '/read'))}>Marcar todo como leído</button>}</header>
          {q.data?.items.length ? <ul>{q.data.items.map((x) => {
            const body = <><strong>{x.title}</strong>{x.body && <div className="muted">{x.body}</div>}<small className="muted">{dateTime(x.createdAt)}</small></>
            const mark = () => { setOpen(false); if (!x.readAt && base === '/api/notifications') run(() => post(`${base}/read?id=${x.id}`)) }
            return <li key={x.id} className={x.readAt ? '' : 'new'}>{x.link ? <Link to={x.link} onClick={mark}>{body}</Link> : <div>{body}</div>}</li>
          })}</ul> : <div className="empty"><p className="muted">No tiene avisos.</p></div>}
        </div>
      )}
    </div>
  )
}

/** Tipos por los que se puede acotar, con el permiso que hace falta para verlos. */
const SEARCH = [['EXPEDIENTE', 'Expedientes', 'cases.read'], ['CLIENTE', 'Clientes', 'clients.read'], ['DOCUMENTO', 'Documentos', 'documents.read'], ['ACTUACION', 'Actuaciones', 'cases.content'], ['COMUNICACION', 'Mensajes', 'communications.use'], ['TAREA', 'Tareas', 'tasks.use'], ['FACTURA', 'Facturas', 'billing.read']] as const

function GlobalSearch() {
  const [text, setText] = useState('')
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(0)
  const [type, setType] = useState('')
  const late = useDebounced(text.trim(), 250)
  const q = useApi<{ type: string; id: string; title: string; detail: string | null; link: string }[]>(open && late.length > 1 ? '/api/search?q=' + encodeURIComponent(late) + (type && '&type=' + type) : null)
  const ref = useOutside(open, () => setOpen(false))
  const input = useRef<HTMLInputElement>(null)
  const go = useNavigate()
  const can = useCan()
  const hits = q.data ?? []
  useEffect(() => setActive(0), [late, type])
  useEffect(() => {
    const key = (e: KeyboardEvent) => { if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); input.current?.focus() } }
    document.addEventListener('keydown', key)
    return () => document.removeEventListener('keydown', key)
  }, [])
  const kinds = SEARCH.filter((x) => can(x[2]))
  const pick = (link: string) => { setOpen(false); setText(''); setType(''); input.current?.blur(); go(link) }
  return (
    <div className="global grow" ref={ref} role="search">
      <label className="search"><input ref={input} type="search" role="combobox" aria-expanded={open && late.length > 1} aria-controls="global-list" aria-label="Buscar en todo el despacho" placeholder="Buscar en todo el despacho (Ctrl K)" value={text} style={{ paddingLeft: 12 }}
        onFocus={() => setOpen(true)} onChange={(e) => { setText(e.target.value); setOpen(true) }}
        onKeyDown={(e) => {
          if (e.key === 'ArrowDown') { e.preventDefault(); setActive((a) => Math.min(hits.length - 1, a + 1)) }
          if (e.key === 'ArrowUp') { e.preventDefault(); setActive((a) => Math.max(0, a - 1)) }
          if (e.key === 'Enter' && hits[active]) pick(hits[active].link)
        }} /></label>
      {open && late.length > 1 && (
        <div className="global-list">
          <div className="global-kinds" role="group" aria-label="Buscar solo en"><button type="button" aria-pressed={!type} onClick={() => setType('')}>Todo</button>{kinds.map(([code, label]) => <button type="button" key={code} aria-pressed={type === code} onClick={() => setType(type === code ? '' : code)}>{label}</button>)}</div>
          <div id="global-list" role="listbox" aria-label="Resultados">
          {q.isPending ? <p className="muted" style={{ padding: 10 }}>Buscando…</p> : hits.length === 0 ? <p className="muted" style={{ padding: 10 }}>Nada coincide con «{late}».</p>
            : hits.map((h, i) => <a key={h.type + h.id + h.title} role="option" aria-selected={i === active} className={i === active ? 'on' : ''} href={h.link} onClick={(e) => { e.preventDefault(); pick(h.link) }}><small>{sentence(h.type)}</small><span>{h.title}</span>{h.detail && <small>{h.detail}</small>}</a>)}
          </div>
        </div>
      )}
    </div>
  )
}

export function Shell({ children }: { children: ReactNode }) {
  const s = useSession()
  const can = useCan()
  const { refresh } = useAuth()
  const { pathname } = useLocation()
  const go = useNavigate()
  const [nav, setNav] = useState(false)
  const [create, setCreate] = useState('')
  useEffect(() => { setNav(false); window.scrollTo(0, 0) }, [pathname])
  const leave = async () => { await post('/api/auth/logout').catch(() => {}); go('/'); refresh() }
  const close = () => setCreate('')
  return (
    <div className="shell">
      <a href="#contenido" className="skip">Ir al contenido</a>
      <nav className={`side ${nav ? 'open' : ''}`} aria-label="Principal">
        <Link to="/" className="brand"><img src="/favicon.svg" alt="" />Folio</Link>
        <ul>{NAV.map((x, i) => x === null ? <li key={i} aria-hidden><hr /></li> : (!x[3] || x[3].some(can)) && <li key={x[0]}><NavLink to={x[0]} end={x[0] === '/'}>{(() => { const I = x[2]; return <I size={18} aria-hidden /> })()}{x[1]}</NavLink></li>)}</ul>
      </nav>
      {/* Atajo para el ratón; con teclado se cierra con el botón del menú, que indica si está abierto. */}
      <div className="nav-shade" aria-hidden onClick={() => setNav(false)} />
      <div style={{ minWidth: 0 }}>
        <header className="top">
          <Button kind="quiet" className="burger icon-only" aria-label="Abrir el menú" aria-expanded={nav} onClick={() => setNav(!nav)}><Burger size={20} /></Button>
          <GlobalSearch />
          <Menu label="Crear" kind="primary" items={[
            can('clients.write') && { text: 'Cliente', run: () => setCreate('client') }, can('cases.write') && { text: 'Expediente', run: () => setCreate('case') }, can('tasks.use') && { text: 'Tarea', run: () => setCreate('task') },
            can('deadlines.write') && { text: 'Plazo', run: () => go('/plazos?nuevo=1') }, can('calendar.use') && { text: 'Cita', run: () => setCreate('meet') }, can('documents.write') && { text: 'Documento', run: () => setCreate('doc') }, can('time.write') && { text: 'Horas', run: () => setCreate('time') },
          ]}><Plus size={17} aria-hidden /><span className="word">Crear</span></Menu>
          {can('ai.use') && <Link to="/asistente" className="btn quiet icon-only" aria-label="Asistente IA"><Sparkles size={19} /></Link>}
          <Bells base="/api/notifications" />
          <Menu label={`Cuenta de ${s.user.name}`} items={[
            ...s.organizations.filter((o) => o.id !== s.organization.id).map((o) => ({ text: `Cambiar a ${o.name}`, run: async () => { await post('/api/auth/switch-org', { orgId: o.id }); go('/'); refresh() } })),
            { text: 'Mi cuenta y seguridad', run: () => go('/configuracion/cuenta') }, { text: 'Cerrar sesión', run: leave },
          ]}><Avatar name={s.user.name} /><span className="word" style={{ textAlign: 'left', lineHeight: 1.2 }}>{s.user.name.split(' ').slice(0, 2).join(' ')}<br /><small className="muted">{s.organization.name}</small></span></Menu>
        </header>
        <main id="contenido" tabIndex={-1}>{children}</main>
      </div>
      {create === 'client' && <NewClient onClose={close} />}
      {create === 'case' && <NewCase onClose={close} />}
      {create === 'task' && <NewTask onClose={close} />}
      {create === 'meet' && <NewAppointment onClose={close} />}
      {create === 'doc' && <NewDocument onClose={close} />}
      {create === 'time' && <NewTime onClose={close} />}
    </div>
  )
}

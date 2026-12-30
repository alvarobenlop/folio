import { ChevronDown, ChevronLeft, ChevronRight, ChevronUp, CircleAlert, Inbox, Lock, MoreHorizontal, Search, X } from 'lucide-react'
import { useEffect, useId, useRef, useState, type ButtonHTMLAttributes, type ReactNode } from 'react'
import { Link, NavLink, useLocation } from 'react-router'
import { ApiError } from '../lib/api'
import { useDebounced, useFilters, useOutside, useTitle, type Page } from '../lib/hooks'
import { daysTo, relative, ink } from '../lib/format'

export function Button({ kind = 'plain', small, busy, children, className = '', ...p }: ButtonHTMLAttributes<HTMLButtonElement> & { kind?: 'primary' | 'plain' | 'danger' | 'quiet'; small?: boolean; busy?: boolean }) {
  return <button type="button" {...p} disabled={p.disabled || busy} aria-busy={busy || undefined} className={`btn ${kind} ${small ? 'small' : ''} ${className}`}>{children}</button>
}

type Tone = 'neutral' | 'blue' | 'green' | 'amber' | 'red'
const TONES: Record<string, Tone> = {
  ACTIVO: 'green', CONFIRMADO: 'blue', CUMPLIDO: 'green', PROPUESTO: 'amber', VENCIDO: 'red', COMPLETADA: 'green', EN_CURSO: 'blue', EN_REVISION: 'blue', BLOQUEADA: 'red', URGENTE: 'red', ALTA: 'amber',
  ENVIADO: 'blue', ACEPTADO: 'green', FACTURADO: 'green', RECHAZADO: 'red', EMITIDA: 'blue', PARCIAL: 'amber', PAGADA: 'green', PENDIENTE_FIRMA: 'amber', FIRMADA: 'green', RECHAZADA: 'red', ERROR: 'red', SIMULADO: 'amber', RECIBIDO: 'neutral',
  PENDIENTE: 'amber', AUTORIZADO: 'green', COMPARTIDO: 'blue', RESTRINGIDO: 'amber', APROBADO: 'green', EJECUTADA: 'green', CONVERTIDO: 'green', ABIERTO: 'blue', OK: 'green', IMPORTADO: 'green', LISTO: 'green', CONFIRMADA: 'green', ACTIVA: 'green', SIMULADA: 'amber',
}
export const Badge = ({ code, tone, children }: { code?: string; tone?: Tone; children: ReactNode }) => <span className={`badge ${tone ?? (code && TONES[code]) ?? 'neutral'}`}>{children}</span>

/** Referencia del expediente, como el sello de una carátula. */
export const Ref = ({ children, color }: { children: ReactNode; color?: string }) => <span className="ref" style={color ? { borderColor: color, color: ink(color) } : undefined}>{children}</span>
export const Dot = ({ color, children }: { color: string; children: ReactNode }) => <span className="dot"><i style={{ background: color }} />{children}</span>
export const Avatar = ({ name, color }: { name: string; color?: string }) => <span className="avatar" style={{ background: color ? ink(color) : '#5b6b7f' }} aria-hidden>{name.split(' ').filter(Boolean).slice(0, 2).map((x) => x[0]).join('').toUpperCase()}</span>

/** Fecha límite con su cercanía; el color nunca es la única señal. */
export function Due({ day, done }: { day: string | null | undefined; done?: boolean }) {
  if (!day) return <span className="muted">Sin fecha</span>
  const n = daysTo(day)
  return <span className={`due ${done ? '' : n < 0 ? 'late' : n <= 1 ? 'soon' : ''}`}><time dateTime={day}>{day.split('-').toReversed().join('/')}</time>{!done && <small>{n < 0 ? `Vencido ${relative(day).toLowerCase()}` : relative(day)}</small>}</span>
}

export function PageHead({ title, children, back, note }: { title: string; children?: ReactNode; back?: [string, string]; note?: ReactNode }) {
  useTitle(title)
  return (
    <header className="page-head">
      <div>
        {back && <Link to={back[0]} className="back"><ChevronLeft size={16} aria-hidden />{back[1]}</Link>}
        <h1>{title}</h1>
        {note && <p className="muted">{note}</p>}
      </div>
      {children && <div className="actions">{children}</div>}
    </header>
  )
}

export function Tabs({ items, label }: { items: [string, string, (number | undefined)?][]; label: string }) {
  const nav = useRef<HTMLElement>(null)
  const { pathname } = useLocation()
  // En pantallas estrechas las pestañas se desplazan: la abierta debe quedar a la vista.
  useEffect(() => {
    const n = nav.current, a = n?.querySelector<HTMLElement>('[aria-current=page]')
    if (n && a) n.scrollLeft = a.offsetLeft - n.offsetLeft - (n.clientWidth - a.offsetWidth) / 2
  }, [pathname, items.length])
  return (
    <nav className="tabs" aria-label={label} ref={nav}>
      {items.map(([to, text, n]) => <NavLink key={to} to={to} end>{text}{n ? <span className="count">{n}</span> : null}</NavLink>)}
    </nav>
  )
}

export const Panel = ({ title, actions, children, flush }: { title?: ReactNode; actions?: ReactNode; children: ReactNode; flush?: boolean }) => (
  <section className={`panel ${flush ? 'flush' : ''}`}>
    {(title || actions) && <header><h2>{title}</h2>{actions && <div className="actions">{actions}</div>}</header>}
    {children}
  </section>
)

export const Empty = ({ title, children, action }: { title: string; children?: ReactNode; action?: ReactNode }) => (
  <div className="empty"><Inbox size={26} aria-hidden /><p><strong>{title}</strong></p>{children && <p className="muted">{children}</p>}{action}</div>
)
export const Skeleton = ({ rows = 5 }: { rows?: number }) => <div className="skeleton" role="status" aria-label="Cargando">{Array.from({ length: rows }, (_, i) => <i key={i} />)}</div>
export function Failure({ error, retry }: { error: Error; retry?: () => void }) {
  const denied = error instanceof ApiError && error.status === 403
  return (
    <div className="empty" role="alert">
      {denied ? <Lock size={26} aria-hidden /> : <CircleAlert size={26} aria-hidden />}
      <p><strong>{denied ? 'No tiene permiso para ver esto' : error instanceof ApiError && error.status === 404 ? 'No encontrado' : 'No se ha podido cargar'}</strong></p>
      <p className="muted">{denied ? 'Pida acceso a la persona que administra el despacho.' : error.message}</p>
      {retry && !denied && <Button onClick={retry}>Reintentar</Button>}
    </div>
  )
}

type Q<T> = { data?: T; isPending: boolean; error: Error | null; refetch: () => unknown }
/** Los tres estados de cualquier carga, en un único sitio. */
export function Load<T>({ q, children, rows }: { q: Q<T>; children: (d: T) => ReactNode; rows?: number }) {
  if (q.data !== undefined) return <>{children(q.data)}</>
  if (q.error) return <Failure error={q.error} retry={() => q.refetch()} />
  return <Skeleton rows={rows} />
}

export type Column<T> = { key: string; label: string; render?: (r: T) => ReactNode; sort?: string; num?: boolean; wide?: boolean; hide?: 'sm' | 'md' }
export function Table<T extends { id: string | number }>({ rows, columns, sort, onSort, caption, selected, onSelect }: { rows: T[]; columns: Column<T>[]; sort?: string; onSort?: (s: string) => void; caption: string; selected?: Set<string>; onSelect?: (s: Set<string>) => void }) {
  const dir = sort?.startsWith('-') ? 'desc' : 'asc'
  const key = sort?.replace('-', '')
  return (
    <div className="table-wrap" tabIndex={0} role="region" aria-label={caption}>
      <table>
        <caption className="sr">{caption}</caption>
        <thead>
          <tr>
            {onSelect && <th className="check"><input type="checkbox" aria-label="Seleccionar todo" checked={rows.length > 0 && rows.every((r) => selected!.has(String(r.id)))} onChange={(e) => onSelect(e.target.checked ? new Set(rows.map((r) => String(r.id))) : new Set())} /></th>}
            {columns.map((c) => (
              <th key={c.key} className={`${c.num ? 'num' : ''} ${c.hide ? 'hide-' + c.hide : ''}`} aria-sort={c.sort && key === c.sort ? (dir === 'desc' ? 'descending' : 'ascending') : undefined}>
                {c.sort && onSort ? <button onClick={() => onSort((key === c.sort && dir !== 'desc' ? '-' : '') + c.sort)}>{c.label}{key === c.sort && (dir === 'desc' ? <ChevronDown size={14} aria-hidden /> : <ChevronUp size={14} aria-hidden />)}</button> : c.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.id}>
              {onSelect && <td className="check"><input type="checkbox" aria-label="Seleccionar fila" checked={selected!.has(String(r.id))} onChange={(e) => { const s = new Set(selected); if (e.target.checked) s.add(String(r.id)); else s.delete(String(r.id)); onSelect(s) }} /></td>}
              {columns.map((c) => <td key={c.key} className={`${c.num ? 'num' : ''} ${c.wide ? 'wide' : ''} ${c.hide ? 'hide-' + c.hide : ''}`}>{c.render ? c.render(r) : ((r as Record<string, unknown>)[c.key] as ReactNode) ?? ''}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export function Pager({ page, onPage }: { page: Page<unknown>; onPage: (n: number) => void }) {
  if (page.total <= page.size) return page.total > 0 ? <p className="pager muted">{page.total === 1 ? '1 resultado' : `${page.total} resultados`}</p> : null
  const last = Math.ceil(page.total / page.size) - 1
  return (
    <nav className="pager" aria-label="Paginación">
      <span className="muted">{page.page * page.size + 1} a {Math.min(page.total, (page.page + 1) * page.size)} de {page.total}</span>
      <Button small disabled={page.page === 0} onClick={() => onPage(page.page - 1)}><ChevronLeft size={16} aria-hidden />Anterior</Button>
      <Button small disabled={page.page >= last} onClick={() => onPage(page.page + 1)}>Siguiente<ChevronRight size={16} aria-hidden /></Button>
    </nav>
  )
}

/** Lista paginada completa: filtros en la URL, orden, vacío, error y permiso. */
export function List<T extends { id: string | number }>({ q, columns, caption, empty }: { q: Q<Page<T>>; columns: Column<T>[]; caption: string; empty: ReactNode }) {
  const { values, set } = useFilters()
  const filtered = Object.keys(values).some((k) => !['page', 'sort', 'abrir'].includes(k))
  return (
    <Load q={q} rows={8}>
      {(p) => p.items.length === 0
        ? filtered ? <Empty title="Nada coincide con estos filtros" action={<Button onClick={() => set(Object.fromEntries(Object.keys(values).map((k) => [k, null])))}>Quitar filtros</Button>} /> : <>{empty}</>
        : <><Table rows={p.items} columns={columns} caption={caption} sort={values.sort} onSort={(s) => set({ sort: s })} /><Pager page={p} onPage={(n) => set({ page: n || null })} /></>}
    </Load>
  )
}

export function SearchBox({ placeholder, name = 'q' }: { placeholder: string; name?: string }) {
  const { values, set } = useFilters()
  const [text, setText] = useState(values[name] ?? '')
  const late = useDebounced(text, 300)
  const sent = useRef(values[name] ?? '')
  useEffect(() => {
    if (late !== sent.current) { sent.current = late; set({ [name]: late }) }
  }, [late, name, set])
  useEffect(() => {
    if ((values[name] ?? '') !== sent.current) { sent.current = values[name] ?? ''; setText(sent.current) }
  }, [values, name])
  return <label className="search"><Search size={16} aria-hidden /><input type="search" value={text} placeholder={placeholder} aria-label={placeholder} onChange={(e) => setText(e.target.value)} /></label>
}

export function FilterSelect({ name, label, options }: { name: string; label: string; options: [string, string][] }) {
  const { values, set } = useFilters()
  return <select className={values[name] ? 'on' : ''} aria-label={label} value={values[name] ?? ''} onChange={(e) => set({ [name]: e.target.value })}><option value="">{label}: todos</option>{options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select>
}
export function FilterDate({ name, label }: { name: string; label: string }) {
  const { values, set } = useFilters()
  return <label className="inline">{label}<input type="date" value={values[name] ?? ''} onChange={(e) => set({ [name]: e.target.value })} /></label>
}
export const Filters = ({ children }: { children: ReactNode }) => <div className="filters" role="search">{children}</div>

export function Menu({ label, items, children, kind = 'quiet' }: { label: string; items: (false | null | undefined | { text: string; run: () => void; danger?: boolean })[]; children?: ReactNode; kind?: 'quiet' | 'plain' | 'primary' }) {
  const [open, setOpen] = useState(false)
  const ref = useOutside(open, () => setOpen(false))
  const list = items.filter((x) => !!x)
  if (!list.length) return null
  return (
    <div className="menu" ref={ref}>
      <button type="button" className={`btn ${kind} ${children ? '' : 'icon-only'}`} aria-haspopup="menu" aria-expanded={open} aria-label={children ? undefined : label} title={children ? label : undefined} onClick={() => setOpen(!open)}>{children ?? <MoreHorizontal size={18} />}</button>
      {open && (
        <div role="menu" onKeyDown={(e) => {
          if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return
          e.preventDefault()
          const all = [...e.currentTarget.querySelectorAll('button')]
          all[(all.indexOf(document.activeElement as HTMLButtonElement) + (e.key === 'ArrowDown' ? 1 : -1) + all.length) % all.length].focus()
        }}>
          {list.map((x, i) => <button key={x.text} role="menuitem" autoFocus={i === 0} className={x.danger ? 'danger' : ''} onClick={() => { setOpen(false); x.run() }}>{x.text}</button>)}
        </div>
      )}
    </div>
  )
}

export function Dialog({ title, onClose, children, size = 'md', side }: { title: string; onClose: () => void; children: ReactNode; size?: 'sm' | 'md' | 'lg'; side?: boolean }) {
  const ref = useRef<HTMLDialogElement>(null)
  const id = useId()
  useEffect(() => {
    const d = ref.current!
    if (!d.open) d.showModal()
  }, [])
  return (
    <dialog ref={ref} className={`${size} ${side ? 'drawer' : ''}`} aria-labelledby={id} onCancel={(e) => { if (e.target === ref.current) { e.preventDefault(); onClose() } }}>
      <header><h2 id={id}>{title}</h2><button type="button" className="icon" aria-label="Cerrar" onClick={onClose}><X size={20} /></button></header>
      <div className="dialog-body">{children}</div>
    </dialog>
  )
}

export function Confirm({ title, children, action, danger, onClose, onConfirm }: { title: string; children?: ReactNode; action: string; danger?: boolean; onClose: () => void; onConfirm: () => Promise<unknown> }) {
  const [busy, setBusy] = useState(false)
  return (
    <Dialog title={title} onClose={onClose} size="sm">
      <div className="stack">{children}</div>
      <footer><Button onClick={onClose}>Cancelar</Button><Button kind={danger ? 'danger' : 'primary'} busy={busy} onClick={async () => { setBusy(true); await onConfirm(); setBusy(false); onClose() }}>{action}</Button></footer>
    </Dialog>
  )
}

export const Facts = ({ items }: { items: [string, ReactNode][] }) => <dl className="facts">{items.filter(([, v]) => v !== null && v !== undefined && v !== '').map(([k, v]) => <div key={k}><dt>{k}</dt><dd>{v}</dd></div>)}</dl>
export const Notice = ({ tone = 'blue', children }: { tone?: Tone; children: ReactNode }) => <div className={`notice ${tone}`}>{children}</div>

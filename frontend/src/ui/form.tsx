import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { api, ApiError, qs } from '../lib/api'
import { useApi, useDebounced, useFilters, useOutside, useRefresh, useStaff, type Page } from '../lib/hooks'
import { Button, Dialog } from './index'
import { toast } from './toast'

type Value = any
export type Values = Record<string, Value>
export type Field = {
  name: string
  label: string
  type?: 'text' | 'email' | 'tel' | 'password' | 'date' | 'datetime-local' | 'number' | 'textarea' | 'select' | 'checkbox' | 'client' | 'case' | 'staff' | 'team' | 'tags' | 'file' | 'files' | 'documents' | 'color'
  options?: [string, string][]
  required?: boolean
  hint?: ReactNode
  show?: (v: Values) => boolean
  half?: boolean
  rows?: number
  max?: number | string
  min?: number | string
  step?: string
  placeholder?: string
  accept?: string
  autoComplete?: string
  /** Texto que ya se conoce del cliente o expediente elegido. */
  initialLabel?: string
}

type Hit = { id: string; label: string; detail?: string }
const SEARCH = {
  client: async (q: string): Promise<Hit[]> => (await api<Page<{ id: string; displayName: string; taxId: string | null }>>('/api/clients' + qs({ q, size: 8 }))).items.map((c) => ({ id: c.id, label: c.displayName, detail: c.taxId ?? undefined })),
  case: async (q: string): Promise<Hit[]> => (await api<Page<{ id: string; reference: string; title: string; clientName: string }>>('/api/cases' + qs({ q, size: 8 }))).items.map((c) => ({ id: c.id, label: `${c.reference} ${c.title}`, detail: c.clientName })),
}

/** Buscador con lista (patrón combobox de ARIA). */
export function Picker({ kind, value, onChange, initialLabel, id, invalid, describedBy, placeholder, required }: { kind: 'client' | 'case'; value: string | null; onChange: (id: string | null, label?: string) => void; initialLabel?: string; id?: string; invalid?: boolean; describedBy?: string; placeholder?: string; required?: boolean }) {
  const [text, setText] = useState(initialLabel ?? '')
  const [open, setOpen] = useState(false)
  const [hits, setHits] = useState<Hit[]>([])
  const [active, setActive] = useState(0)
  const late = useDebounced(text, 200)
  const list = useId()
  const label = useRef(initialLabel ?? '')
  const close = () => { setOpen(false); setText(label.current) }
  const ref = useOutside(open, close)
  useEffect(() => { if (!value) { label.current = ''; setText('') } }, [value])
  useEffect(() => { if (value && initialLabel && !label.current) { label.current = initialLabel; setText(initialLabel) } }, [value, initialLabel])
  useEffect(() => {
    if (!open) return
    let live = true
    SEARCH[kind](late === label.current ? '' : late).then((h) => { if (live) { setHits(h); setActive(0) } }).catch(() => live && setHits([]))
    return () => { live = false }
  }, [late, open, kind])
  const choose = (h: Hit) => { label.current = h.label; setText(h.label); setOpen(false); onChange(h.id, h.label) }
  return (
    <div className="picker" ref={ref}>
      <input id={id} role="combobox" aria-expanded={open} aria-controls={list} aria-autocomplete="list" aria-activedescendant={open && hits[active] ? `${list}-${active}` : undefined} aria-invalid={invalid || undefined} aria-describedby={describedBy} aria-required={required || undefined} autoComplete="off"
        value={text} placeholder={placeholder ?? (kind === 'client' ? 'Buscar por nombre o NIF' : 'Buscar por referencia, asunto o cliente')}
        onFocus={() => setOpen(true)} onChange={(e) => { setText(e.target.value); setOpen(true); if (!e.target.value) { label.current = ''; onChange(null) } }}
        onKeyDown={(e) => {
          if (e.key === 'ArrowDown') { e.preventDefault(); setOpen(true); setActive((a) => Math.min(hits.length - 1, a + 1)) }
          if (e.key === 'ArrowUp') { e.preventDefault(); setActive((a) => Math.max(0, a - 1)) }
          if (e.key === 'Enter' && open && hits[active]) { e.preventDefault(); choose(hits[active]) }
          if (e.key === 'Escape' && open) { e.preventDefault(); e.stopPropagation(); close() }
          if (e.key === 'Tab' && open) close()
        }} />
      {open && <ul id={list} role="listbox">{hits.length === 0 ? <li className="muted none">Sin resultados</li> : hits.map((h, i) => <li key={h.id} id={`${list}-${i}`} role="option" aria-selected={i === active} onMouseDown={(e) => { e.preventDefault(); choose(h) }}><span>{h.label}</span>{h.detail && <small>{h.detail}</small>}</li>)}</ul>}
    </div>
  )
}

function CaseDocuments({ caseId, value, onChange }: { caseId?: string; value: string[]; onChange: (v: string[]) => void }) {
  const q = useApi<Page<{ id: string; name: string }>>(caseId ? '/api/documents' + qs({ caseId, size: 100 }) : null)
  if (!caseId) return <p className="muted">Elija antes el expediente.</p>
  if (!q.data?.items.length) return <p className="muted">El expediente no tiene documentos.</p>
  return <div className="checks">{q.data.items.map((d) => <label key={d.id}><input type="checkbox" checked={value.includes(d.id)} onChange={(e) => onChange(e.target.checked ? [...value, d.id] : value.filter((x) => x !== d.id))} />{d.name}</label>)}</div>
}

function Control({ f, id, value, set, invalid, describedBy, all }: { f: Field; id: string; value: Value; set: (v: Value, label?: string) => void; invalid: boolean; describedBy?: string; all: Values }) {
  const staff = useStaff()
  const a = { id, 'aria-invalid': invalid || undefined, 'aria-describedby': describedBy, required: f.required }
  switch (f.type) {
    case 'textarea': return <textarea {...a} rows={f.rows ?? 4} value={value ?? ''} placeholder={f.placeholder} onChange={(e) => set(e.target.value)} />
    case 'select': return <select {...a} value={value ?? ''} onChange={(e) => set(e.target.value)}>{(!f.required || !value) && <option value="">{f.placeholder ?? (f.required ? 'Elija una opción' : 'Sin indicar')}</option>}{f.options!.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select>
    case 'staff': return <select {...a} value={value ?? ''} onChange={(e) => set(e.target.value)}>{(!f.required || !value) && <option value="">{f.placeholder ?? 'Sin asignar'}</option>}{staff.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}</select>
    case 'team': return <div className="checks" role="group" aria-label={f.label}>{staff.map((s) => <label key={s.id}><input type="checkbox" checked={(value ?? []).includes(s.id)} onChange={(e) => set(e.target.checked ? [...(value ?? []), s.id] : (value ?? []).filter((x: string) => x !== s.id))} />{s.name}</label>)}</div>
    case 'documents': return <CaseDocuments caseId={all.caseId} value={value ?? []} onChange={set} />
    case 'client': case 'case': return <Picker kind={f.type} id={id} value={value ?? null} onChange={set} initialLabel={f.initialLabel} invalid={invalid} describedBy={describedBy} required={f.required} />
    case 'tags': return <input {...a} value={Array.isArray(value) ? value.join(', ') : (value ?? '')} placeholder="Separadas por comas" onChange={(e) => set(e.target.value)} />
    case 'file': case 'files': return <input {...a} type="file" multiple={f.type === 'files'} accept={f.accept} onChange={(e) => set(f.type === 'files' ? [...e.target.files!] : e.target.files![0])} />
    default: return <input {...a} type={f.type ?? 'text'} value={value ?? ''} min={f.min} max={f.max} step={f.step} maxLength={typeof f.max === 'number' && !['number'].includes(f.type ?? '') ? f.max : undefined} placeholder={f.placeholder} autoComplete={f.autoComplete ?? 'off'} onChange={(e) => set(e.target.value)} />
  }
}

const blank = (v: Value) => v === undefined || v === null || v === '' || (Array.isArray(v) && v.length === 0)
/** Vacíos como null y listas de etiquetas como lista: lo que espera la API. */
export const clean = (fields: Field[], v: Values): Values => {
  const out: Values = { ...v }
  for (const f of fields) {
    if (f.show && !f.show(v)) { out[f.name] = f.type === 'checkbox' ? false : null; continue }
    if (f.type === 'tags') out[f.name] = Array.isArray(v[f.name]) ? v[f.name] : String(v[f.name] ?? '').split(',').map((x) => x.trim()).filter(Boolean)
    else if (f.type === 'checkbox') out[f.name] = !!v[f.name]
    else if (f.type === 'number') out[f.name] = blank(v[f.name]) ? null : Number(v[f.name])
    else if (f.type !== 'team' && f.type !== 'documents' && blank(v[f.name])) out[f.name] = null
  }
  return out
}

export function Form({ fields, initial = {}, submit, onSubmit, onCancel, children, extra }: { fields: Field[]; initial?: Values; submit: string; onSubmit: (v: Values) => Promise<unknown>; onCancel?: () => void; children?: (v: Values, set: (o: Values) => void) => ReactNode; extra?: ReactNode }) {
  const [v, setV] = useState<Values>(initial)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [general, setGeneral] = useState('')
  const [busy, setBusy] = useState(false)
  const root = useRef<HTMLFormElement>(null)
  const uid = useId()
  const shown = fields.filter((f) => !f.show || f.show(v))
  const set = (o: Values) => setV((p) => ({ ...p, ...o }))
  const focusFirst = () => setTimeout(() => (root.current?.querySelector('[aria-invalid=true]') as HTMLElement | null)?.focus())
  async function send(e: FormEvent) {
    e.preventDefault()
    e.stopPropagation()
    const bad: Record<string, string> = {}
    for (const f of shown) {
      if (f.required && f.type !== 'checkbox' && blank(v[f.name])) bad[f.name] = f.type === 'file' || f.type === 'files' ? 'Elija un archivo' : 'Este dato es obligatorio'
      else if (f.type === 'email' && v[f.name] && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(v[f.name])) bad[f.name] = 'Escriba un correo válido, como nombre@dominio.es'
    }
    setErrors(bad)
    setGeneral('')
    if (Object.keys(bad).length) return focusFirst()
    setBusy(true)
    try {
      await onSubmit(clean(fields, v))
    } catch (err) {
      const x = err as ApiError
      const own = Object.fromEntries(Object.entries(x.fields ?? {}).filter(([k]) => shown.some((f) => f.name === k)))
      setErrors(own)
      const rest = Object.entries(x.fields ?? {}).filter(([k]) => !own[k]).map(([, m]) => m)
      setGeneral(Object.keys(own).length && !rest.length ? '' : rest.length ? rest.join('. ') : x.message)
      focusFirst()
    } finally {
      setBusy(false)
    }
  }
  return (
    <form ref={root} onSubmit={send} noValidate className="form">
      {general && <div className="notice red" role="alert">{general}</div>}
      <div className="grid">
        {shown.map((f) => {
          const id = `${uid}-${f.name}`
          const err = errors[f.name]
          const describedBy = [err && id + '-e', f.hint && id + '-h'].filter(Boolean).join(' ') || undefined
          const change = (value: Value, label?: string) => { set({ [f.name]: value, ...(label ? { [f.name + 'Label']: label } : {}) }); if (err) setErrors(({ [f.name]: _, ...r }) => r) }
          if (f.type === 'checkbox') return <div key={f.name} className="field check"><label><input id={id} type="checkbox" checked={!!v[f.name]} aria-describedby={describedBy} onChange={(e) => change(e.target.checked)} />{f.label}</label>{f.hint && <small id={id + '-h'}>{f.hint}</small>}</div>
          const group = f.type === 'team' || f.type === 'documents'
          return (
            <div key={f.name} className={`field ${f.half ? 'half' : ''}`}>
              {group ? <span className="label">{f.label}</span> : <label htmlFor={id}>{f.label}{!f.required && <em> (opcional)</em>}</label>}
              <Control f={f} id={id} value={v[f.name]} set={change} invalid={!!err} describedBy={describedBy} all={v} />
              {err && <small className="error" id={id + '-e'}>{err}</small>}
              {f.hint && <small id={id + '-h'}>{f.hint}</small>}
            </div>
          )
        })}
      </div>
      {children?.(v, set)}
      <footer>{extra}{onCancel && <Button onClick={onCancel}>Cancelar</Button>}<Button kind="primary" type="submit" busy={busy}>{submit}</Button></footer>
    </form>
  )
}

/** Formulario en diálogo. Al terminar avisa, refresca y cierra. */
export function FormModal({ title, done, onClose, onSubmit, size, intro, ...p }: Omit<Parameters<typeof Form>[0], 'onCancel'> & { title: string; done?: string | ((r: any) => string); onClose: () => void; size?: 'sm' | 'md' | 'lg'; intro?: ReactNode }) {
  const refresh = useRefresh()
  return (
    <Dialog title={title} onClose={onClose} size={size}>
      {intro}
      <Form {...p} onCancel={onClose} onSubmit={async (v) => {
        const r = await onSubmit(v)
        if (done) toast(typeof done === 'function' ? done(r) : done)
        refresh()
        onClose()
      }} />
    </Dialog>
  )
}

/** Filtro de una lista por cliente o por expediente. Vive en la dirección de la página, como los demás. */
export function FilterEntity({ kind }: { kind: 'client' | 'case' }) {
  const { values, set } = useFilters()
  const name = kind === 'client' ? 'clientId' : 'caseId', id = values[name]
  const q = useApi<Values>(id ? (kind === 'client' ? '/api/clients/' : '/api/cases/') + id : null)
  const label = q.data && (kind === 'case' ? `${q.data.case.reference} ${q.data.case.title}` : q.data.legalName ?? [q.data.firstName, q.data.lastName].filter(Boolean).join(' '))
  return <div style={{ flex: '1 1 220px', maxWidth: 340 }}><Picker kind={kind} value={id ?? null} initialLabel={label || undefined} onChange={(x) => set({ [name]: x })} placeholder={kind === 'client' ? 'Filtrar por cliente' : 'Filtrar por expediente'} /></div>
}

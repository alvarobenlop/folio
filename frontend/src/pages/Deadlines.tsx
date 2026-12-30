import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { api, post, put, upload } from '../lib/api'
import { date, dateTime, isoDay } from '../lib/format'
import { useAct, useApi, useCatalogs, useFilters, useRefresh, useStaff, type Page } from '../lib/hooks'
import { DEADLINE, FINDING, JURISDICTION, options, ORIGIN, RECEIPT, span, readAs } from '../lib/labels'
import { useCan, useSession } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Due, Empty, Facts, FilterDate, Filters, FilterSelect, Load, Menu, Notice, PageHead, Pager, Panel, Ref, SearchBox, Table, Tabs } from '../ui'
import { Form, FormModal, Picker, type Values } from '../ui/form'
import { toast } from '../ui/toast'
import { Preview } from './Preview'

export type Calc = { receivedOn: string; notifiedOn: string; startsOn: string; dueOn: string; graceOn: string | null; steps: string[]; excluded: string[]; warnings: string[] }
export type Deadline = { id: string; caseId: string; caseReference: string; caseTitle: string; clientName: string; areaColor: string; title: string; notifiedOn: string | null; dueOn: string; computedDueOn: string | null; graceUntil: string | null; court: string | null; responsibleId: string | null; responsibleName: string | null; status: string; origin: string; notes: string | null; ruleId: string | null; ruleName: string | null; calculation: { rule: string; result: Calc } | null; confirmedByName: string | null; confirmedAt: string | null; completedAt: string | null; version: number }
type Rule = { id: string; name: string; jurisdiction: string; quantity: number; unit: string; augustExcluded: boolean; christmasExcluded: boolean; weekendsExcluded: boolean; graceNextDay: boolean; legalBasis: string; sourceUrl: string; notes: string | null; verifiedOn: string; validFrom: string | null; active: boolean }
type Cal = { id: string; scope: string; regionCode: string | null; name: string; source: string; sourceUrl: string | null; years: number[]; own: boolean }

const DeadlineTabs = () => {
  const can = useCan()
  return <Tabs label="Plazos" items={[['/plazos', 'Plazos'], ...(can('deadlines.write') ? [['/plazos/notificaciones', 'Notificaciones judiciales'] as [string, string]] : []), ['/plazos/reglas', 'Reglas y festivos']]} />
}

export function Deadlines() {
  const { values, set, query } = useFilters()
  const q = useApi<Page<Deadline>>('/api/deadlines' + query({ nuevo: '' }), { keep: true })
  const staff = useStaff()
  const can = useCan()
  const [create, setCreate] = useState(false)
  const add = can('deadlines.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Nuevo plazo</Button>
  const filtered = Object.keys(values).some((k) => !['page', 'nuevo'].includes(k))
  return (
    <>
      <PageHead title="Plazos procesales">{add}</PageHead>
      <DeadlineTabs />
      <Filters><SearchBox placeholder="Plazo, expediente o cliente" /><FilterSelect name="status" label="Situación" options={[['ACTIVOS', 'Abiertos'], ...options(DEADLINE).filter(([k]) => k !== 'VENCIDO')]} /><FilterSelect name="responsibleId" label="Responsable" options={staff.map((s) => [s.id, s.name])} /><FilterDate name="from" label="Desde" /><FilterDate name="to" label="Hasta" /></Filters>
      <Panel flush><Load q={q} rows={8}>{(p) => p.items.length === 0 ? <Empty title={filtered ? 'Nada coincide con estos filtros' : 'Sin plazos'} action={filtered ? undefined : add} /> : <><DeadlineTable rows={p.items} /><Pager page={p} onPage={(n) => set({ page: n || null })} /></>}</Load></Panel>
      {(create || values.nuevo) && <DeadlineForm onClose={() => { setCreate(false); set({ nuevo: null }) }} />}
    </>
  )
}

export function DeadlineTable({ rows, inCase }: { rows: Deadline[]; inCase?: string }) {
  const can = useCan()
  const { run } = useAct()
  const [open, setOpen] = useState<string>('')
  const [edit, setEdit] = useState<Deadline | null>(null)
  const [cancel, setCancel] = useState<Deadline | null>(null)
  const shown = rows.find((r) => r.id === open)
  const finished = (d: Deadline) => ['CUMPLIDO', 'CANCELADO'].includes(d.status)
  const actions = (d: Deadline) => [
    can('deadlines.confirm') && d.status === 'PROPUESTO' && { text: 'Confirmar plazo', run: () => run(() => post(`/api/deadlines/${d.id}/confirm`), 'Plazo confirmado') },
    can('deadlines.write') && d.status === 'CONFIRMADO' && { text: 'Marcar como cumplido', run: () => run(() => post(`/api/deadlines/${d.id}/complete`), 'Plazo cumplido') },
    can('deadlines.write') && !finished(d) && { text: 'Editar', run: () => setEdit(d) }, can('deadlines.write') && !finished(d) && { text: 'Cancelar plazo', danger: true, run: () => setCancel(d) },
  ]
  return (
    <>
      <Table rows={rows} caption="Plazos" columns={[
        { key: 'dueOn', label: 'Vence', render: (d) => <Due day={d.dueOn} done={finished(d)} /> },
        { key: 'title', label: 'Plazo', wide: true, render: (d) => <><button className="link" onClick={() => setOpen(d.id)}>{d.title}</button><small>{d.ruleName ?? 'Fecha escrita a mano'}</small></> },
        ...(inCase ? [] : [{ key: 'case', label: 'Expediente', render: (d: Deadline) => <><Link to={`/expedientes/${d.caseId}/plazos`}><Ref color={d.areaColor}>{d.caseReference}</Ref></Link><small className="hide-sm">{d.clientName}</small></> }]),
        { key: 'responsibleName', label: 'Responsable', hide: 'sm' }, { key: 'status', label: 'Situación', render: (d) => <Badge code={d.status}>{DEADLINE[d.status]}</Badge> },
        { key: 'x', label: '', render: (d) => <Menu label={'Acciones de ' + d.title} items={actions(d)} /> },
      ]} />
      {shown && (
        <Dialog title={shown.title} onClose={() => setOpen('')}>
          <div className="row between"><Due day={shown.dueOn} done={finished(shown)} /><Badge code={shown.status}>{DEADLINE[shown.status]}</Badge></div>
          <Facts items={[['Expediente', <Link key="case" to={'/expedientes/' + shown.caseId}>{shown.caseReference} {shown.caseTitle}</Link>], ['Responsable', shown.responsibleName], ['Órgano', shown.court], ['Origen', ORIGIN[shown.origin]], ['Notificado', date(shown.notifiedOn)], ['Confirmado por', shown.confirmedByName && `${shown.confirmedByName}, ${dateTime(shown.confirmedAt)}`], ['Cumplido', dateTime(shown.completedAt)], ['Notas', shown.notes]]} />
          {shown.calculation && <Trace c={shown.calculation.result} />}
          {shown.computedDueOn && shown.computedDueOn !== shown.dueOn && <Notice tone="amber">La fecha se cambió a mano. El cálculo daba {date(shown.computedDueOn)}.</Notice>}
          {shown.status === 'PROPUESTO' && can('deadlines.confirm') && <footer><Button kind="primary" onClick={() => run(() => post(`/api/deadlines/${shown.id}/confirm`), 'Plazo confirmado')}>He comprobado la fecha, confirmar</Button></footer>}
        </Dialog>
      )}
      {edit && <DeadlineForm deadline={edit} caseId={edit.caseId} caseLabel={`${edit.caseReference} ${edit.caseTitle}`} onClose={() => setEdit(null)} />}
      {cancel && <FormModal title="Cancelar plazo" size="sm" fields={[{ name: 'reason', label: 'Motivo', type: 'textarea', rows: 2, required: true }]} submit="Cancelar plazo" done="Plazo cancelado" onClose={() => setCancel(null)} onSubmit={(v) => post(`/api/deadlines/${cancel.id}/cancel`, v)} />}
    </>
  )
}

/** Cómo se ha llegado a la fecha, paso a paso. */
export const Trace = ({ c }: { c: Calc }) => (
  <div className="stack">
    <h3>Cómo se ha calculado</h3>
    <ol className="steps">{c.steps.map((s, i) => <li key={i}><span>{s}</span></li>)}</ol>
    {c.excluded.length > 0 && <details><summary>Días que no cuentan ({c.excluded.length})</summary><ul style={{ padding: '8px 0 0 18px' }}>{c.excluded.map((e, i) => <li key={i}>{e}</li>)}</ul></details>}
    {c.graceOn && <p>Puede presentarse hasta las 15:00 del {date(c.graceOn)}.</p>}
    {c.warnings.map((w, i) => <Notice key={i} tone="amber">{w}</Notice>)}
  </div>
)

function useCalcFields() {
  const rules = useApi<Rule[]>('/api/deadline-rules').data ?? []
  const local = (useApi<Cal[]>('/api/calendars').data ?? []).filter((c) => c.scope === 'LOCAL')
  const catalogs = useCatalogs()
  return { rules, local, regions: catalogs?.regions ?? [] }
}

export function DeadlineForm({ onClose, caseId, caseLabel, deadline }: { onClose: () => void; caseId?: string; caseLabel?: string; deadline?: Deadline }) {
  const s = useSession()
  const can = useCan()
  const refresh = useRefresh()
  const { rules, local, regions } = useCalcFields()
  const [calc, setCalc] = useState<{ key: string; r: Calc } | null>(null)
  const [error, setError] = useState('')
  const calcOf = (v: Values) => ({ ruleId: v.ruleId || null, notifiedOn: v.notifiedOn || null, mode: v.mode, quantity: v.quantity ? Number(v.quantity) : null, regionCode: v.regionCode || null, localCalendarId: v.localCalendarId || null })
  const byRule = (v: Values) => v.how === 'REGLA'
  const save = async (v: Values, confirm: boolean) => {
    const body = { caseId: v.caseId, title: v.title, court: v.court, responsibleId: v.responsibleId, notes: v.notes, version: deadline?.version, ...(byRule(v) ? { calculation: calcOf(v), dueOn: v.override || null } : { dueOn: v.dueOn }) }
    const r = deadline ? await put<{ id: string }>('/api/deadlines/' + deadline.id, body) : await post<{ id: string }>('/api/deadlines', body)
    const id = deadline?.id ?? r.id
    if (confirm) await post(`/api/deadlines/${id}/confirm`)
    toast(confirm ? 'Plazo guardado y confirmado' : 'Plazo guardado, pendiente de confirmar')
    refresh()
    onClose()
  }
  return (
    <Dialog title={deadline ? 'Editar plazo' : 'Nuevo plazo'} onClose={onClose} size="lg">
      <Form submit={deadline ? 'Guardar cambios' : 'Guardar plazo'} onCancel={onClose} onSubmit={(v) => save(v, !!v.confirm)}
        initial={deadline ? { ...deadline, how: 'FECHA' } : { caseId, how: 'REGLA', mode: 'LEXNET_ACCESO', notifiedOn: isoDay(), regionCode: s.organization.regionCode, responsibleId: s.user.id }}
        fields={[
          { name: 'title', label: 'Plazo', required: true, placeholder: 'Contestar a la demanda' }, { name: 'caseId', label: 'Expediente', type: 'case', required: true, initialLabel: caseLabel },
          { name: 'responsibleId', label: 'Responsable', type: 'staff', half: true }, { name: 'court', label: 'Órgano', half: true },
          { name: 'how', label: 'Fecha', type: 'select', required: true, options: [['REGLA', 'Calcularla con una regla procesal'], ['FECHA', 'Escribir la fecha de vencimiento']] },
          { name: 'dueOn', label: 'Vence el', type: 'date', required: true, show: (v) => !byRule(v) },
          { name: 'ruleId', label: 'Regla', type: 'select', required: true, show: byRule, options: rules.map((r) => [r.id, `${r.name} (${r.quantity ? span(r.quantity, r.unit) : 'el órgano fija la duración'})`]) },
          { name: 'mode', label: 'Cómo se recibió', type: 'select', options: options(RECEIPT), required: true, show: byRule, half: true }, { name: 'notifiedOn', label: 'Fecha', type: 'date', required: true, show: byRule, half: true },
          { name: 'quantity', label: 'Duración que fija la resolución', type: 'number', min: 1, max: 400, show: byRule, half: true, hint: 'Solo si es distinta de la regla.' }, { name: 'regionCode', label: 'Comunidad del órgano', type: 'select', options: regions.map((r) => [r.code, r.name]), show: byRule, half: true },
          { name: 'localCalendarId', label: 'Fiestas locales', type: 'select', options: local.map((c) => [c.id, c.name]), show: byRule, half: true, hint: 'Se añaden en Configuración, con su fuente.' }, { name: 'override', label: 'Usar otra fecha', type: 'date', show: byRule, half: true, hint: 'Queda anotado que se cambió el resultado.' },
          { name: 'notes', label: 'Notas', type: 'textarea', rows: 2 }, { name: 'confirm', label: 'He comprobado la fecha y confirmo el plazo', type: 'checkbox', show: () => can('deadlines.confirm') && deadline?.status !== 'CONFIRMADO', hint: 'Sin confirmar, el plazo queda como propuesta.' },
        ]}>
        {(v) => {
          if (!byRule(v)) return null
          const input = calcOf(v)
          const key = JSON.stringify(input)
          const rule = rules.find((r) => r.id === v.ruleId)
          return (
            <div className="stack">
              {rule && <p className="muted">{rule.legalBasis}. {rule.notes}</p>}
              {rule && <Provisions rule={rule} />}
              <div><Button disabled={!input.ruleId || !input.notifiedOn} onClick={async () => { setError(''); try { setCalc({ key, r: await post<Calc>('/api/deadlines/calculate', input) }) } catch (e) { setCalc(null); setError((e as Error).message) } }}>Calcular la fecha</Button></div>
              {error && <Notice tone="red">{error}</Notice>}
              {calc?.key === key && <div className="proposal" aria-live="polite"><p>Vence el <strong style={{ fontSize: '1.2rem' }}>{date(calc.r.dueOn)}</strong></p><Trace c={calc.r} /></div>}
            </div>
          )
        }}
      </Form>
    </Dialog>
  )
}

type Provision = { law: string; article: string; validFrom: string; url: string; consultedOn: string; body: string }

/** Texto literal del BOE que funda la regla. */
function Provisions({ rule, open = false }: { rule: Rule; open?: boolean }) {
  const [show, setShow] = useState(open)
  const q = useApi<Provision[]>(show ? `/api/deadline-rules/${rule.id}/provisions` : null)
  if (!show) return <div><Button onClick={() => setShow(true)}>Ver el texto legal</Button></div>
  return <Load q={q}>{(l) => <div className="stack">{l.map((p) => (
    <article key={p.law + p.article} className="law"><h3>{p.law}, artículo {p.article}</h3><p className="muted">Redacción vigente desde el {date(p.validFrom)}. Consultada el {date(p.consultedOn)}. <a href={p.url} target="_blank" rel="noreferrer">Abrir en el BOE</a></p>{p.body.split('\n').slice(1).map((t, i) => <p key={i}>{t}</p>)}</article>
  ))}</div>}</Load>
}

export function Rules() {
  const rules = useApi<Rule[]>('/api/deadline-rules?all=true')
  const cals = useApi<Cal[]>('/api/calendars')
  const [shown, setShown] = useState<Rule | null>(null)
  return (
    <>
      {shown && <Dialog title={shown.name} onClose={() => setShown(null)} size="lg"><Provisions rule={shown} open /></Dialog>}
      <PageHead title="Reglas y festivos" note="Folio propone fechas con estas reglas. La comprobación final corresponde siempre a un profesional." />
      <DeadlineTabs />
      <div className="stack wide">
        <Panel title="Reglas procesales" flush><Load q={rules}>{(l) => <Table rows={l} caption="Reglas" columns={[
          { key: 'name', label: 'Regla', wide: true, render: (r) => <>{r.name}<small>{r.notes}</small></> }, { key: 'jurisdiction', label: 'Orden', hide: 'sm', render: (r) => JURISDICTION[r.jurisdiction] ?? r.jurisdiction }, { key: 'quantity', label: 'Duración', render: (r) => (r.quantity ? span(r.quantity, r.unit) : 'La fija el órgano') },
          { key: 'x', label: 'No cuenta', hide: 'md', render: (r) => [r.weekendsExcluded && 'fines de semana y festivos', r.augustExcluded && 'agosto', r.christmasExcluded && '24 de diciembre a 6 de enero'].filter(Boolean).join(', ') || 'Cuentan todos los días' }, { key: 'legalBasis', label: 'Fundamento', wide: true, render: (r) => <button className="link" onClick={() => setShown(r)}>{r.legalBasis}</button> }, { key: 'validFrom', label: 'Redacción desde', hide: 'md', render: (r) => date(r.validFrom) }, { key: 'verifiedOn', label: 'Contrastada', hide: 'md', render: (r) => date(r.verifiedOn) },
        ]} />}</Load></Panel>
        <Panel title="Calendarios de festivos" flush><Load q={cals}>{(l) => <Table rows={l} caption="Calendarios" columns={[{ key: 'name', label: 'Calendario' }, { key: 'scope', label: 'Ámbito', render: (c) => ({ NACIONAL: 'Nacional', AUTONOMICO: 'Autonómico', LOCAL: 'Local' })[c.scope] ?? c.scope }, { key: 'years', label: 'Años', render: (c) => c.years.join(' y ') }, { key: 'source', label: 'Fuente', wide: true, render: (c) => (c.sourceUrl ? <a href={c.sourceUrl} target="_blank" rel="noreferrer">{c.source}</a> : c.source) }]} />}</Load></Panel>
      </div>
    </>
  )
}

// ---------- Notificaciones judiciales ----------
export type Reading = { documentType: string; summary: string | null; findings: { field: string; value: string; page: number | null; quote: string; confidence: string }[]; deadlines: { title: string; quantity: number | null; unit: string | null; page: number | null; quote: string }[]; obligations: string[]; tasks: string[] }
type NoticeRow = { id: string; documentId: string; documentName: string; status: string; receivedOn: string; extraction: Reading | null; suggestedCaseId: string | null; suggestedCaseReference: string | null; suggestedCaseTitle: string | null; caseId: string | null; caseReference: string | null; reviewedByName: string | null; reviewedAt: string | null; createdAt: string }

export function Notices() {
  const { values, set } = useFilters()
  const status = values.status ?? 'PENDIENTE'
  const q = useApi<NoticeRow[]>('/api/notices?status=' + (status === 'TODAS' ? '' : status))
  const [up, setUp] = useState(false)
  const [open, setOpen] = useState('')
  const add = <Button kind="primary" onClick={() => setUp(true)}>Importar notificaciones</Button>
  return (
    <>
      <PageHead title="Notificaciones judiciales" note="Descargue las notificaciones desde LexNET y súbalas aquí en PDF o ZIP. Folio no se conecta a LexNET.">{add}</PageHead>
      <DeadlineTabs />
      <Filters><select aria-label="Situación" value={status} onChange={(e) => set({ status: e.target.value })}><option value="PENDIENTE">Por revisar</option><option value="CONFIRMADA">Incorporadas</option><option value="DESCARTADA">Descartadas</option><option value="TODAS">Todas</option></select></Filters>
      <Panel flush><Load q={q}>{(l) => l.length === 0 ? <Empty title={status === 'PENDIENTE' ? 'Nada por revisar' : 'Sin notificaciones'} action={status === 'PENDIENTE' ? add : undefined} /> : <Table rows={l} caption="Notificaciones" columns={[
        { key: 'documentName', label: 'Notificación', wide: true, render: (n) => <><button className="link" onClick={() => setOpen(n.id)}>{n.documentName}</button><small>{n.extraction?.documentType && readAs(n.extraction.documentType)}</small></> }, { key: 'receivedOn', label: 'Recibida', render: (n) => date(n.receivedOn) },
        { key: 'case', label: 'Expediente', render: (n) => (n.caseId ? <Link to={'/expedientes/' + n.caseId}><Ref>{n.caseReference}</Ref></Link> : n.suggestedCaseReference ? <><Ref>{n.suggestedCaseReference}</Ref><small>Propuesto</small></> : <span className="muted">Sin identificar</span>) },
        { key: 'status', label: 'Situación', render: (n) => <Badge code={n.status}>{{ PENDIENTE: 'Por revisar', CONFIRMADA: 'Incorporada', DESCARTADA: 'Descartada' }[n.status]}</Badge> }, { key: 'reviewedByName', label: 'Revisó', hide: 'sm' },
      ]} />}</Load></Panel>
      {up && <FormModal title="Importar notificaciones" initial={{ receivedOn: isoDay() }} fields={[{ name: 'files', label: 'Archivos PDF o ZIP', type: 'files', required: true, accept: '.pdf,.zip' }, { name: 'receivedOn', label: 'Fecha en que se recibieron', type: 'date', required: true, max: isoDay() }]} submit="Importar y leer" onClose={() => setUp(false)}
        onSubmit={async (v) => { const r = await upload<{ ids: string[]; rejected: { file: string; reason: string }[] }>('/api/notices/import', { files: v.files, receivedOn: v.receivedOn }); r.rejected.forEach((x) => toast(`${x.file}: ${x.reason}`, 'error')); if (r.ids.length) { toast(r.ids.length === 1 ? 'Notificación importada' : `${r.ids.length} notificaciones importadas`); if (r.ids.length === 1) setOpen(r.ids[0]) } }} />}
      {open && <NoticeReview id={open} onClose={() => setOpen('')} />}
    </>
  )
}

/** Nada se incorpora hasta que una persona revisa y confirma. */
function NoticeReview({ id, onClose }: { id: string; onClose: () => void }) {
  const q = useApi<NoticeRow>('/api/notices/' + id)
  return <Dialog title="Revisar notificación" side onClose={onClose}><Load q={q}>{(n) => (n.status === 'PENDIENTE' ? <NoticeForm n={n} onClose={onClose} /> : <><Facts items={[['Documento', n.documentName], ['Recibida', date(n.receivedOn)], ['Expediente', n.caseId && <Link to={'/expedientes/' + n.caseId}>{n.caseReference}</Link>], ['Revisada por', n.reviewedByName && `${n.reviewedByName}, ${dateTime(n.reviewedAt)}`]]} /><Preview id={n.documentId} mime="application/pdf" /></>)}</Load></Dialog>
}

type Plan = { on: boolean; title: string; ruleId: string; mode: string; quantity: string; result?: Calc; error?: string }
function NoticeForm({ n, onClose }: { n: NoticeRow; onClose: () => void }) {
  const s = useSession()
  const go = useNavigate()
  const { rules } = useCalcFields()
  const { run, busy } = useAct()
  const x = n.extraction
  const [caseId, setCase] = useState<string | null>(n.suggestedCaseId)
  const [received, setReceived] = useState(n.receivedOn)
  const [name, setName] = useState(n.documentName)
  const [log, setLog] = useState(true)
  const [title, setTitle] = useState(x?.documentType ? `Notificación: ${readAs(x.documentType)}` : 'Notificación recibida')
  const [plans, setPlans] = useState<Plan[]>((x?.deadlines ?? []).map((d) => ({ on: false, title: d.title, ruleId: '', mode: 'LEXNET_ACCESO', quantity: d.quantity ? String(d.quantity) : '' })))
  const [tasks, setTasks] = useState((x?.tasks ?? []).map((t) => ({ on: true, title: t })))
  const [discard, setDiscard] = useState(false)
  const set = (i: number, o: Partial<Plan>) => setPlans((p) => p.map((y, j) => (j === i ? { ...y, ...o, ...('ruleId' in o || 'mode' in o || 'quantity' in o ? { result: undefined, error: undefined } : {}) } : y)))
  const body = (p: Plan) => ({ ruleId: p.ruleId, notifiedOn: received, mode: p.mode, quantity: p.quantity ? Number(p.quantity) : null, regionCode: s.organization.regionCode })
  const ready = plans.filter((p) => p.on)
  const send = () => run(async () => {
    await post(`/api/notices/${n.id}/confirm`, { caseId, receivedOn: received, documentName: name, activity: { create: log, title, description: x?.summary ?? null }, deadlines: ready.map((p) => ({ caseId, title: p.title, calculation: body(p), responsibleId: null, origin: 'NOTIFICACION', sourceDocumentId: n.documentId })), tasks: tasks.filter((t) => t.on && t.title.trim()).map((t) => ({ title: t.title, caseId, priority: 'ALTA', collaboratorIds: [], documentIds: [n.documentId] })) })
    onClose()
    go(`/expedientes/${caseId}/${ready.length ? 'plazos' : 'bitacora'}`)
  }, 'Notificación incorporada al expediente')
  return (
    <div className="stack wide">
      <Preview id={n.documentId} mime="application/pdf" />
      {x ? <section className="stack"><h3>Lo que se ha leído</h3><p className="prose">{x.summary}</p><Findings r={x} /></section> : <Notice tone="amber">No se ha podido leer el texto. Complete los datos a mano.</Notice>}
      <section className="stack">
        <h3>Incorporar al expediente</h3>
        <div className="field"><label htmlFor="n-case">Expediente</label><Picker id="n-case" kind="case" value={caseId} onChange={(v) => setCase(v)} initialLabel={n.suggestedCaseId ? `${n.suggestedCaseReference} ${n.suggestedCaseTitle}` : undefined} />{n.suggestedCaseId && <small>Propuesto porque coinciden los autos, el NIG o las partes. Compruébelo.</small>}</div>
        <div className="grid"><div className="field half"><label htmlFor="n-date">Recibida el</label><input id="n-date" type="date" value={received} max={isoDay()} onChange={(e) => { setReceived(e.target.value); setPlans((p) => p.map((y) => ({ ...y, result: undefined }))) }} /></div><div className="field half"><label htmlFor="n-name">Nombre del documento</label><input id="n-name" value={name} onChange={(e) => setName(e.target.value)} /></div></div>
        <div className="checks"><label><input type="checkbox" checked={log} onChange={(e) => setLog(e.target.checked)} />Anotar en la bitácora</label>{log && <input aria-label="Título de la actuación" value={title} onChange={(e) => setTitle(e.target.value)} />}</div>
      </section>
      <section className="stack">
        <h3>Plazos</h3>
        {x && x.deadlines.length === 0 && <p className="muted">No se ha encontrado ninguna referencia a plazos. Revise el documento.</p>}
        {plans.map((p, i) => (
          <div key={i} className="proposal">
            <label className="row"><input type="checkbox" checked={p.on} onChange={(e) => set(i, { on: e.target.checked })} />Crear este plazo</label>
            {x?.deadlines[i] && <p className="sources" style={{ margin: 0, border: 0, padding: 0 }}><q>{x.deadlines[i].quote}</q></p>}
            {p.on && <>
              <input aria-label="Nombre del plazo" value={p.title} onChange={(e) => set(i, { title: e.target.value })} />
              <div className="grid"><select aria-label="Regla procesal" value={p.ruleId} onChange={(e) => set(i, { ruleId: e.target.value })}><option value="">Elija la regla</option>{rules.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}</select><select aria-label="Cómo se recibió" value={p.mode} onChange={(e) => set(i, { mode: e.target.value })}>{options(RECEIPT).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
              <div className="row"><label className="row">Duración<input type="number" min={1} style={{ width: 90 }} value={p.quantity} onChange={(e) => set(i, { quantity: e.target.value })} /></label><Button small disabled={!p.ruleId} onClick={async () => { try { set(i, { result: await post<Calc>('/api/deadlines/calculate', body(p)) }) } catch (e) { set(i, { error: (e as Error).message }) } }}>Calcular</Button></div>
              {p.error && <Notice tone="red">{p.error}</Notice>}{p.result && <><p>Vence el <strong>{date(p.result.dueOn)}</strong></p><Trace c={p.result} /></>}
            </>}
          </div>
        ))}
        <div><Button small onClick={() => setPlans([...plans, { on: true, title: '', ruleId: '', mode: 'LEXNET_ACCESO', quantity: '' }])}>Añadir plazo</Button></div>
      </section>
      <section className="stack"><h3>Tareas</h3>{tasks.map((t, i) => <div key={i} className="row" style={{ flexWrap: 'nowrap' }}><input type="checkbox" aria-label="Crear esta tarea" checked={t.on} onChange={(e) => setTasks(tasks.map((y, j) => (j === i ? { ...y, on: e.target.checked } : y)))} /><input aria-label="Tarea" value={t.title} onChange={(e) => setTasks(tasks.map((y, j) => (j === i ? { ...y, title: e.target.value } : y)))} /></div>)}<div><Button small onClick={() => setTasks([...tasks, { on: true, title: '' }])}>Añadir tarea</Button></div></section>
      <Notice>Los plazos se crean sin confirmar: quien lleve el asunto debe comprobar la fecha.</Notice>
      <footer><Button onClick={() => setDiscard(true)}>Descartar</Button><Button kind="primary" busy={busy} disabled={!caseId || !name.trim() || ready.some((p) => !p.result || !p.title.trim())} onClick={send}>Confirmar e incorporar</Button></footer>
      {ready.some((p) => !p.result) && <p className="muted" style={{ textAlign: 'right' }}>Calcule antes los plazos marcados.</p>}
      {discard && <Confirm title="Descartar notificación" action="Descartar" danger onClose={() => setDiscard(false)} onConfirm={async () => { await run(() => api(`/api/notices/${n.id}/discard`, { method: 'POST' }), 'Notificación descartada'); onClose() }}><p>No se incorporará a ningún expediente. Seguirá en la lista de descartadas.</p></Confirm>}
    </div>
  )
}

export const Findings = ({ r }: { r: Reading }) => r.findings.length === 0 ? null : (
  <div className="table-wrap"><table><thead><tr><th>Dato</th><th>Valor</th><th>Dónde consta</th><th>Fiabilidad</th></tr></thead><tbody>
    {r.findings.map((f, i) => <tr key={i}><td>{FINDING[f.field] ?? f.field}</td><td>{f.value}</td><td className="wide"><q>{f.quote}</q>{f.page && <small>Página {f.page}</small>}</td><td><Badge tone={f.confidence === 'ALTA' ? 'green' : f.confidence === 'MEDIA' ? 'amber' : 'red'}>{f.confidence?.charAt(0) + f.confidence?.slice(1).toLowerCase()}</Badge></td></tr>)}
  </tbody></table></div>
)

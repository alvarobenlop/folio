import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { del, post, put } from '../lib/api'
import { date, hours, isoDay, money } from '../lib/format'
import { useAct, useApi, useFilters, useStaff, type Page } from '../lib/hooks'
import { EXPENSE, MOVEMENT, options, PERIOD, TREATMENT } from '../lib/labels'
import { useCan, useSession } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Empty, FilterDate, FilterSelect, Filters, List, Load, Menu, Notice, PageHead, Panel, Ref, Table } from '../ui'
import { FilterEntity, FormModal, type Values } from '../ui/form'
import { BillingTabs, type Invoice } from './Billing'
import { NewTime } from './quick'

type InCase = { onClose: () => void; caseId?: string; caseLabel?: string }
const CaseCell = ({ r }: { r: { caseId: string; caseReference: string } }) => <Link to={`/expedientes/${r.caseId}/economia`}><Ref>{r.caseReference}</Ref></Link>
const PENDING: [string, string][] = [['true', 'Por facturar'], ['false', 'Facturado']]

type Entry = { id: string; caseId: string; caseReference: string; caseTitle: string; userId: string; userName: string; workedOn: string; minutes: number; activityType: string; description: string | null; rate: number | null; amount: number | null; billable: boolean; invoiceId: string | null; invoiceNumber: string | null }
export function TimePage() {
  const { query } = useFilters()
  const q = useApi<Page<Entry>>('/api/time-entries' + query(), { keep: true })
  const staff = useStaff()
  const s = useSession()
  const can = useCan()
  const { run } = useAct()
  const [edit, setEdit] = useState<Entry | 'new' | null>(null)
  const [remove, setRemove] = useState<Entry | null>(null)
  const add = <Button kind="primary" onClick={() => setEdit('new')}><Plus size={17} aria-hidden />Registrar horas</Button>
  return (
    <>
      <PageHead title="Horas">{add}</PageHead>
      <BillingTabs />
      <Filters><FilterEntity kind="case" /><FilterSelect name="userId" label="Persona" options={staff.map((x) => [x.id, x.name])} /><FilterSelect name="pending" label="Facturación" options={PENDING} /><FilterDate name="from" label="Desde" /><FilterDate name="to" label="Hasta" /></Filters>
      <Panel flush><List q={q} caption="Horas" empty={<Empty title="Sin horas registradas" action={add} />} columns={[{ key: 'workedOn', label: 'Día', render: (t) => date(t.workedOn) }, { key: 'activityType', label: 'Actividad', wide: true, render: (t) => <>{t.activityType}<small>{t.description}</small></> }, { key: 'case', label: 'Expediente', render: (t) => <CaseCell r={t} /> }, { key: 'userName', label: 'Persona', hide: 'sm' }, { key: 'minutes', label: 'Tiempo', num: true, render: (t) => hours(t.minutes) }, ...(can('billing.read') ? [{ key: 'amount', label: 'Importe', num: true, hide: 'sm' as const, render: (t: Entry) => (t.billable ? money(t.amount) : 'No se cobra') }] : []), { key: 'state', label: 'Situación', hide: 'sm', render: (t) => (t.invoiceId ? <Link to={'/facturacion/facturas/' + t.invoiceId}>{t.invoiceNumber ?? 'En borrador'}</Link> : t.billable ? 'Por facturar' : 'No facturable') }, { key: 'x', label: '', render: (t) => !t.invoiceId && (t.userId === s.user.id || can('billing.write')) && <Menu label="Acciones" items={[{ text: 'Editar', run: () => setEdit(t) }, { text: 'Eliminar', danger: true, run: () => setRemove(t) }]} /> }]} /></Panel>
      {edit && <NewTime entry={edit === 'new' ? undefined : edit} onClose={() => setEdit(null)} />}
      {remove && <Confirm title="Eliminar horas" action="Eliminar" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/time-entries/' + remove.id), 'Horas eliminadas')}><p>{hours(remove.minutes)} de {remove.activityType.toLowerCase()} del {date(remove.workedOn)}.</p></Confirm>}
    </>
  )
}

export function ExpenseForm({ onClose, caseId, caseLabel }: InCase) {
  return <FormModal title="Registrar gasto o suplido" initial={{ caseId, kind: 'TASA', treatment: 'SUPLIDO', incurredOn: isoDay(), vatRate: 21, billable: true }} submit="Registrar" done="Registrado" onClose={onClose}
    fields={[{ name: 'caseId', label: 'Expediente', type: 'case', required: true, initialLabel: caseLabel }, { name: 'kind', label: 'Tipo', type: 'select', required: true, options: options(EXPENSE), half: true }, { name: 'treatment', label: 'Tratamiento', type: 'select', required: true, options: options(TREATMENT), half: true, hint: 'Suplido: pagado en nombre y por cuenta del cliente, con el justificante a su nombre.' }, { name: 'description', label: 'Descripción', required: true }, { name: 'incurredOn', label: 'Fecha', type: 'date', required: true, max: isoDay(), half: true }, { name: 'amount', label: 'Importe (€)', type: 'number', min: 0.01, step: '0.01', required: true, half: true }, { name: 'vatRate', label: 'IVA al facturarlo (%)', type: 'number', min: 0, step: '0.01', half: true, show: (v) => v.treatment === 'GASTO' }, { name: 'documentIds', label: 'Justificante', type: 'documents', hint: 'Elija uno.' }, { name: 'billable', label: 'Se repercute al cliente', type: 'checkbox' }]}
    onSubmit={({ documentIds, ...v }) => post('/api/expenses', { ...v, vatRate: v.vatRate ?? 0, documentId: documentIds?.[0] ?? null })} />
}

type Expense = { id: string; caseId: string; caseReference: string; kind: string; treatment: string; description: string; incurredOn: string; amount: number; documentId: string | null; documentName: string | null; billable: boolean; invoiceId: string | null; invoiceNumber: string | null; createdByName: string | null }
export function Expenses() {
  const { query } = useFilters()
  const q = useApi<Page<Expense>>('/api/expenses' + query(), { keep: true })
  const can = useCan()
  const { run } = useAct()
  const [create, setCreate] = useState(false)
  const [remove, setRemove] = useState<Expense | null>(null)
  const add = can('billing.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Registrar gasto</Button>
  return (
    <>
      <PageHead title="Gastos y suplidos">{add}</PageHead>
      <BillingTabs />
      <Filters><FilterEntity kind="case" /><FilterSelect name="treatment" label="Tratamiento" options={options(TREATMENT)} /><FilterSelect name="pending" label="Facturación" options={PENDING} /></Filters>
      <Panel flush><List q={q} caption="Gastos y suplidos" empty={<Empty title="Sin gastos" action={add} />} columns={[{ key: 'incurredOn', label: 'Fecha', render: (e) => date(e.incurredOn) }, { key: 'description', label: 'Gasto', wide: true, render: (e) => <>{e.description}<small>{EXPENSE[e.kind]}</small></> }, { key: 'case', label: 'Expediente', render: (e) => <CaseCell r={e} /> }, { key: 'treatment', label: 'Tratamiento', hide: 'sm', render: (e) => <Badge tone={e.treatment === 'SUPLIDO' ? 'blue' : 'neutral'}>{e.treatment === 'SUPLIDO' ? 'Suplido' : 'Gasto'}</Badge> }, { key: 'doc', label: 'Justificante', hide: 'sm', render: (e) => (e.documentId ? <Link to={'/documentos?abrir=' + e.documentId}>{e.documentName}</Link> : <span className="muted">Falta</span>) }, { key: 'amount', label: 'Importe', num: true, render: (e) => money(e.amount) }, { key: 'state', label: 'Situación', hide: 'sm', render: (e) => (e.invoiceId ? <Link to={'/facturacion/facturas/' + e.invoiceId}>{e.invoiceNumber ?? 'En borrador'}</Link> : e.billable ? 'Por facturar' : 'No se repercute') }, { key: 'x', label: '', render: (e) => !e.invoiceId && can('billing.write') && <Menu label="Acciones" items={[{ text: 'Eliminar', danger: true, run: () => setRemove(e) }]} /> }]} /></Panel>
      {create && <ExpenseForm onClose={() => setCreate(false)} />}
      {remove && <Confirm title="Eliminar gasto" action="Eliminar" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/expenses/' + remove.id), 'Gasto eliminado')}><p>{remove.description}, {money(remove.amount)}</p></Confirm>}
    </>
  )
}

export function RetainerForm({ onClose, caseId, caseLabel }: InCase) {
  return <FormModal title="Solicitar provisión de fondos" size="sm" initial={{ caseId, concept: 'Provisión de fondos' }} fields={[{ name: 'caseId', label: 'Expediente', type: 'case', required: true, initialLabel: caseLabel }, { name: 'concept', label: 'Concepto', required: true }, { name: 'requestedAmount', label: 'Importe (€)', type: 'number', min: 0.01, step: '0.01', required: true }]} submit="Solicitar" done="Provisión solicitada" onClose={onClose} onSubmit={(v) => post('/api/retainers', v)} />
}

type Retainer = { id: string; caseId: string; caseReference: string; clientId: string; clientName: string; concept: string; requestedAmount: number; requestedOn: string; received: number; used: number; returned: number; balance: number }
export function Retainers() {
  const { values, set } = useFilters()
  const q = useApi<Retainer[]>('/api/retainers' + (values.caseId ? '?caseId=' + values.caseId : ''))
  const can = useCan()
  const [create, setCreate] = useState(false)
  const open = q.data?.find((r) => r.id === values.abrir)
  const add = can('billing.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Solicitar provisión</Button>
  return (
    <>
      <PageHead title="Provisiones de fondos" note="Es dinero del cliente. No cuenta como ingreso hasta que se aplica a una factura.">{add}</PageHead>
      <BillingTabs />
      <Filters><FilterEntity kind="case" /></Filters>
      <Panel flush><Load q={q}>{(l) => l.length === 0 ? <Empty title="Sin provisiones" action={add} /> : <Table rows={l} caption="Provisiones" columns={[{ key: 'concept', label: 'Provisión', wide: true, render: (r) => <><button className="link" onClick={() => set({ abrir: r.id })}>{r.concept}</button><small>{r.clientName}, {date(r.requestedOn)}</small></> }, { key: 'case', label: 'Expediente', render: (r) => <CaseCell r={r} /> }, { key: 'requestedAmount', label: 'Solicitado', num: true, hide: 'sm', render: (r) => money(r.requestedAmount) }, { key: 'received', label: 'Recibido', num: true, hide: 'sm', render: (r) => money(r.received) }, { key: 'used', label: 'Aplicado', num: true, hide: 'sm', render: (r) => money(r.used) }, { key: 'returned', label: 'Devuelto', num: true, hide: 'md', render: (r) => money(r.returned) }, { key: 'balance', label: 'Disponible', num: true, render: (r) => <strong>{money(r.balance)}</strong> }]} />}</Load></Panel>
      {create && <RetainerForm onClose={() => setCreate(false)} />}
      {open && <Movements r={open} onClose={() => set({ abrir: null })} />}
    </>
  )
}

function Movements({ r, onClose }: { r: Retainer; onClose: () => void }) {
  const q = useApi<{ id: string; kind: string; amount: number; movedOn: string; invoiceNumber: string | null; note: string | null; author: string | null }[]>(`/api/retainers/${r.id}/movements`)
  const invoices = useApi<Page<Invoice>>(`/api/invoices?clientId=${r.clientId}&size=100`)
  const can = useCan()
  const [key, setKey] = useState('')
  const open = invoices.data?.items.filter((i) => ['EMITIDA', 'PARCIAL'].includes(i.status) && i.type === 'F1') ?? []
  return (
    <Dialog title={r.concept} onClose={onClose}>
      <div className="row between"><p>Disponible: <strong>{money(r.balance)}</strong></p>{can('billing.write') && <Button kind="primary" onClick={() => setKey(crypto.randomUUID())}>Añadir movimiento</Button>}</div>
      <Load q={q} rows={3}>{(l) => l.length === 0 ? <p className="muted">Sin movimientos.</p> : <ul className="items">{l.map((m) => <li key={m.id}><div>{MOVEMENT[m.kind]}{m.invoiceNumber && ` ${m.invoiceNumber}`}<small>{date(m.movedOn)}{m.note && `, ${m.note}`}. {m.author}</small></div><strong>{money(m.kind === 'COBRO' ? m.amount : -m.amount)}</strong></li>)}</ul>}</Load>
      {key && <FormModal title="Movimiento de la provisión" size="sm" initial={{ kind: 'COBRO', movedOn: isoDay() }} fields={[{ name: 'kind', label: 'Movimiento', type: 'select', required: true, options: options(MOVEMENT) }, { name: 'invoiceId', label: 'Factura', type: 'select', required: true, show: (v) => v.kind === 'APLICACION_FACTURA', options: open.map((i) => [i.id, `${i.fullNumber}, pendiente ${money(i.total - i.paidAmount)}`]) }, { name: 'amount', label: 'Importe (€)', type: 'number', min: 0.01, step: '0.01', required: true }, { name: 'movedOn', label: 'Fecha', type: 'date', required: true, max: isoDay() }, { name: 'note', label: 'Nota' }]} submit="Guardar movimiento" done="Movimiento guardado" onClose={() => setKey('')} onSubmit={(v) => post(`/api/retainers/${r.id}/movements`, { ...v, idempotencyKey: key })} />}
    </Dialog>
  )
}

type Fee = Values & { id: string; clientName: string; caseId: string | null; caseReference: string | null; name: string; amount: number; period: string; nextInvoiceOn: string; vatRate: number; active: boolean }
export function Fees() {
  const q = useApi<Fee[]>('/api/recurring-fees')
  const can = useCan()
  const [edit, setEdit] = useState<Values | null>(null)
  const add = can('billing.write') && <Button kind="primary" onClick={() => setEdit({ period: 'MENSUAL', nextInvoiceOn: isoDay(), vatRate: 21, active: true })}><Plus size={17} aria-hidden />Nueva iguala</Button>
  return (
    <>
      <PageHead title="Igualas" note="Cada periodo se prepara una factura en borrador. Emitirla sigue siendo decisión suya.">{add}</PageHead>
      <BillingTabs />
      <Panel flush><Load q={q}>{(l) => l.length === 0 ? <Empty title="Sin igualas" action={add} /> : <Table rows={l} caption="Igualas" columns={[{ key: 'name', label: 'Iguala', wide: true, render: (f) => <>{f.name}<small>{f.clientName}</small></> }, { key: 'case', label: 'Expediente', hide: 'sm', render: (f) => f.caseReference && <Ref>{f.caseReference}</Ref> }, { key: 'amount', label: 'Importe', num: true, render: (f) => money(f.amount) }, { key: 'period', label: 'Periodo', render: (f) => PERIOD[f.period] }, { key: 'nextInvoiceOn', label: 'Próxima factura', hide: 'sm', render: (f) => date(f.nextInvoiceOn) }, { key: 'active', label: 'Situación', render: (f) => <Badge tone={f.active ? 'green' : 'neutral'}>{f.active ? 'Activa' : 'Parada'}</Badge> }, { key: 'x', label: '', render: (f) => can('billing.write') && <Button small onClick={() => setEdit(f)}>Editar</Button> }]} />}</Load></Panel>
      {edit && <FormModal title={edit.id ? 'Editar iguala' : 'Nueva iguala'} initial={edit} fields={[{ name: 'clientId', label: 'Cliente', type: 'client', required: true, initialLabel: edit.clientName }, { name: 'caseId', label: 'Expediente', type: 'case', initialLabel: edit.caseReference }, { name: 'name', label: 'Concepto', required: true }, { name: 'amount', label: 'Importe sin IVA (€)', type: 'number', min: 0.01, step: '0.01', required: true, half: true }, { name: 'vatRate', label: 'IVA (%)', type: 'number', min: 0, step: '0.01', required: true, half: true }, { name: 'period', label: 'Periodo', type: 'select', required: true, options: options(PERIOD), half: true }, { name: 'nextInvoiceOn', label: 'Próxima factura', type: 'date', required: true, half: true }, { name: 'active', label: 'Activa', type: 'checkbox' }]} submit="Guardar iguala" done="Iguala guardada" onClose={() => setEdit(null)} onSubmit={(v) => (edit.id ? put('/api/recurring-fees/' + edit.id, v) : post('/api/recurring-fees', v))} />}
    </>
  )
}

/** Reúne lo pendiente de un expediente en un borrador de factura. */
export function InvoiceCaseForm({ caseId, onClose }: { caseId: string; onClose: () => void }) {
  const time = useApi<Page<Entry>>(`/api/time-entries?caseId=${caseId}&pending=true&size=100`)
  const spent = useApi<Page<Expense>>(`/api/expenses?caseId=${caseId}&pending=true&size=100`)
  const go = useNavigate()
  const { run, busy } = useAct()
  // Se guarda lo que la persona descarta, no lo marcado: así, si la lista se actualiza sola, lo descartado no vuelve a marcarse.
  const [out, setOut] = useState<Set<string>>(new Set())
  const kept = (l?: { id: string }[]) => new Set((l ?? []).filter((x) => !out.has(x.id)).map((x) => x.id))
  const choose = (l?: { id: string }[]) => (on: Set<string>) => setOut((o) => { const n = new Set(o); l?.forEach((x) => on.has(x.id) ? n.delete(x.id) : n.add(x.id)); return n })
  const t = kept(time.data?.items), e = kept(spent.data?.items)
  const total = (time.data?.items ?? []).filter((x) => t.has(x.id)).reduce((a, x) => a + Number(x.amount ?? 0), 0) + (spent.data?.items ?? []).filter((x) => e.has(x.id)).reduce((a, x) => a + Number(x.amount), 0)
  const empty = time.data?.items.length === 0 && spent.data?.items.length === 0
  return (
    <Dialog title="Preparar factura" size="lg" onClose={onClose}>
      {empty ? <Notice>No hay horas ni gastos pendientes en este expediente. Puede crear la factura desde Facturación.</Notice> : <>
        <Load q={time} rows={3}>{(p) => p.items.length === 0 ? null : <Table rows={p.items} caption="Horas por facturar" selected={t} onSelect={choose(p.items)} columns={[{ key: 'workedOn', label: 'Día', render: (x) => date(x.workedOn) }, { key: 'activityType', label: 'Horas', wide: true, render: (x) => <>{x.activityType}<small>{x.description}</small></> }, { key: 'minutes', label: 'Tiempo', num: true, render: (x) => hours(x.minutes) }, { key: 'amount', label: 'Importe', num: true, render: (x) => money(x.amount) }]} />}</Load>
        <Load q={spent} rows={3}>{(p) => p.items.length === 0 ? null : <Table rows={p.items} caption="Gastos por facturar" selected={e} onSelect={choose(p.items)} columns={[{ key: 'incurredOn', label: 'Fecha', render: (x) => date(x.incurredOn) }, { key: 'description', label: 'Gasto', wide: true, render: (x) => <>{x.description}<small>{x.treatment === 'SUPLIDO' ? 'Suplido, sin IVA' : 'Gasto repercutido'}</small></> }, { key: 'amount', label: 'Importe', num: true, render: (x) => money(x.amount) }]} />}</Load>
        <p>Seleccionado: <strong>{money(total)}</strong> antes de impuestos</p>
      </>}
      <footer><Button onClick={onClose}>Cancelar</Button><Button kind="primary" busy={busy} disabled={t.size + e.size === 0} onClick={() => run(async () => { const r = await post<{ id: string }>('/api/invoices/from-case', { caseId, timeEntryIds: [...t], expenseIds: [...e] }); onClose(); go('/facturacion/facturas/' + r.id) }, 'Factura en borrador')}>Crear borrador</Button></footer>
    </Dialog>
  )
}

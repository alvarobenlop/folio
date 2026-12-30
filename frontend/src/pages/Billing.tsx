import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { del, download, post, put } from '../lib/api'
import { addDays, date, dateTime, isoDay, money } from '../lib/format'
import { useAct, useApi, useFilters, useRefresh, type Page } from '../lib/hooks'
import { BUDGET, INVOICE, LETTER, LINE, options, PAYMENT } from '../lib/labels'
import { useCan, useSession } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Due, Empty, Facts, FilterDate, FilterSelect, Filters, List, Load, Menu, Notice, PageHead, Panel, Ref, SearchBox, Table, Tabs } from '../ui'
import { Form, FormModal, type Values } from '../ui/form'
import { toast } from '../ui/toast'
import { blankLine, cleanLines, LineEditor, TotalsView } from './lines'

export function BillingTabs() {
  const can = useCan()
  return <Tabs label="Facturación" items={[...(can('billing.read') ? [['/facturacion', 'Facturas'], ['/facturacion/presupuestos', 'Presupuestos'], ['/facturacion/encargos', 'Hojas de encargo']] : []), ...(can('time.write') ? [['/facturacion/horas', 'Horas']] : []), ...(can('billing.read') ? [['/facturacion/gastos', 'Gastos y suplidos'], ['/facturacion/provisiones', 'Provisiones'], ['/facturacion/igualas', 'Igualas']] : []), ...(can('billing.write') ? [['/facturacion/conciliacion', 'Conciliación']] : [])] as [string, string][]} />
}

export type Invoice = { id: string; fullNumber: string | null; series: string; type: string; clientId: string; clientName: string; caseId: string | null; caseReference: string | null; issueDate: string | null; dueDate: string | null; status: string; overdue: boolean; paymentMethod: string | null; irpfRate: number; subtotal: number; vatAmount: number; irpfAmount: number; disbursements: number; total: number; paidAmount: number; notes: string | null; customerName: string | null; customerTaxId: string | null; customerAddress: string | null; issuerName: string | null; issuerTaxId: string | null; issuerAddress: string | null; rectifiesId: string | null; rectifiesNumber: string | null; rectifiedById: string | null; rectifiedByNumber: string | null; rectificationReason: string | null; hash: string | null; version: number }
export const InvoiceBadge = ({ i }: { i: { status: string; overdue: boolean } }) => <Badge code={i.overdue ? 'VENCIDO' : i.status}>{i.overdue ? 'Vencida' : INVOICE[i.status]}</Badge>

export function BillingHome() {
  const { query } = useFilters()
  const q = useApi<Page<Invoice>>('/api/invoices' + query(), { keep: true })
  const sum = useApi<{ invoicedMonth: number; outstanding: number; overdue: number; drafts: number; collectedMonth: number }>('/api/billing/summary')
  const can = useCan()
  const go = useNavigate()
  const [create, setCreate] = useState(false)
  const add = can('billing.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Nueva factura</Button>
  return (
    <>
      <PageHead title="Facturación">{add}</PageHead>
      <BillingTabs />
      {sum.data && <div className="figures"><div><b>{money(sum.data.invoicedMonth)}</b><span>Facturado este mes, sin IVA</span></div><div><b>{money(sum.data.collectedMonth)}</b><span>Cobrado este mes</span></div><div><b>{money(sum.data.outstanding)}</b><span>Pendiente de cobro</span></div><Link to="/facturacion?status=VENCIDA" className={Number(sum.data.overdue) > 0 ? 'late' : ''}><b>{money(sum.data.overdue)}</b><span>Vencido</span></Link><Link to="/facturacion?status=BORRADOR"><b>{sum.data.drafts}</b><span>Borradores</span></Link></div>}
      <Filters><SearchBox placeholder="Número o cliente" /><FilterSelect name="status" label="Estado" options={[...options(INVOICE), ['VENCIDA', 'Vencida']]} /><FilterDate name="from" label="Desde" /><FilterDate name="to" label="Hasta" /></Filters>
      <Panel flush><List q={q} caption="Facturas" empty={<Empty title="Sin facturas" action={add} />} columns={[
        { key: 'fullNumber', label: 'Número', sort: 'fullNumber', render: (i) => <><Link to={'/facturacion/facturas/' + i.id}>{i.fullNumber ?? 'Borrador'}</Link>{i.type !== 'F1' && <small>Rectificativa</small>}</> }, { key: 'clientName', label: 'Cliente', sort: 'clientName', wide: true, render: (i) => <>{i.clientName}{i.caseReference && <small><Ref>{i.caseReference}</Ref></small>}</> },
        { key: 'issueDate', label: 'Emitida', sort: 'issueDate', hide: 'sm', render: (i) => date(i.issueDate) }, { key: 'dueDate', label: 'Vence', sort: 'dueDate', hide: 'sm', render: (i) => <Due day={i.dueDate} done={!['EMITIDA', 'PARCIAL'].includes(i.status) || i.type !== 'F1'} /> }, { key: 'status', label: 'Estado', render: (i) => <InvoiceBadge i={i} /> },
        { key: 'total', label: 'Total', sort: 'total', num: true, render: (i) => money(i.total) }, { key: 'pending', label: 'Pendiente', num: true, hide: 'sm', render: (i) => (['EMITIDA', 'PARCIAL'].includes(i.status) && i.type === 'F1' ? money(i.total - i.paidAmount) : '') },
      ]} /></Panel>
      {create && <InvoiceForm onClose={() => setCreate(false)} onSaved={(id) => go('/facturacion/facturas/' + id)} />}
    </>
  )
}

export function InvoiceForm({ invoice, lines, onClose, onSaved }: { invoice?: Invoice; lines?: Values[]; onClose: () => void; onSaved?: (id: string) => void }) {
  const s = useSession()
  const refresh = useRefresh()
  return (
    <Dialog title={invoice ? 'Editar borrador' : 'Nueva factura'} size="lg" onClose={onClose}>
      <Form submit="Guardar borrador" onCancel={onClose} initial={{ series: 'F', dueDate: addDays(isoDay(), s.organization.invoiceDueDays), paymentMethod: 'TRANSFERENCIA', irpfRate: 0, ...invoice, lines: lines?.length ? lines : [blankLine()] }}
        fields={[{ name: 'clientId', label: 'Cliente', type: 'client', required: true, initialLabel: invoice?.clientName }, { name: 'caseId', label: 'Expediente', type: 'case', initialLabel: invoice?.caseReference ?? undefined }, { name: 'dueDate', label: 'Vence el', type: 'date', half: true }, { name: 'paymentMethod', label: 'Forma de pago', type: 'select', options: options(PAYMENT), half: true }, { name: 'irpfRate', label: 'Retención IRPF (%)', type: 'number', min: 0, max: 100, step: '0.01', half: true, hint: `Solo si el cliente es empresa o profesional. Habitual: ${s.organization.defaultIrpf} %.` }, { name: 'series', label: 'Serie', half: true, max: 10, required: true }, { name: 'notes', label: 'Notas en la factura', type: 'textarea', rows: 2 }]}
        onSubmit={async (v) => { const b = { ...v, irpfRate: v.irpfRate ?? 0, lines: cleanLines(v.lines) }; const r = invoice ? await put<{ id: string }>('/api/invoices/' + invoice.id, b) : await post<{ id: string }>('/api/invoices', b); toast('Borrador guardado'); refresh(); onClose(); onSaved?.(invoice?.id ?? r.id) }}>
        {(v, set) => <LineEditor lines={v.lines} irpf={Number(v.irpfRate || 0)} onChange={(l) => set({ lines: l })} />}
      </Form>
    </Dialog>
  )
}

export type Budget = Values & { id: string; number: string; clientId: string; clientName: string; title: string; status: string; total: number }
export function Budgets() {
  const { query } = useFilters()
  const q = useApi<Page<Budget>>('/api/budgets' + query(), { keep: true })
  const can = useCan()
  const add = can('billing.write') && <Link className="btn primary" to="/facturacion/presupuestos/nuevo"><Plus size={17} aria-hidden />Nuevo presupuesto</Link>
  return (
    <>
      <PageHead title="Presupuestos">{add}</PageHead>
      <BillingTabs />
      <Filters><SearchBox placeholder="Número, título o cliente" /><FilterSelect name="status" label="Estado" options={options(BUDGET)} /></Filters>
      <Panel flush><List q={q} caption="Presupuestos" empty={<Empty title="Sin presupuestos" action={add} />} columns={[{ key: 'number', label: 'Número', sort: 'number', render: (b) => <Link to={'/facturacion/presupuestos/' + b.id}>{b.number}</Link> }, { key: 'title', label: 'Presupuesto', wide: true, render: (b) => <>{b.title}<small>{b.clientName}</small></> }, { key: 'issueDate', label: 'Fecha', sort: 'issueDate', hide: 'sm', render: (b) => date(b.issueDate) }, { key: 'validUntil', label: 'Válido hasta', hide: 'md', render: (b) => date(b.validUntil) }, { key: 'status', label: 'Estado', render: (b) => <Badge code={b.status}>{BUDGET[b.status]}</Badge> }, { key: 'total', label: 'Total', sort: 'total', num: true, render: (b) => money(b.total) }]} /></Panel>
    </>
  )
}

function BudgetForm({ budget, lines, done }: { budget?: Budget; lines?: Values[]; done: (id: string) => void }) {
  const { values } = useFilters()
  const client = useApi<Values>(!budget && values.clientId ? '/api/clients/' + values.clientId : null)
  const kase = useApi<{ case: Values }>(!budget && values.caseId ? '/api/cases/' + values.caseId : null)
  const refresh = useRefresh()
  if ((values.clientId && client.isLoading) || (values.caseId && kase.isLoading)) return null
  const c = client.data
  return (
    <Form submit={budget ? 'Guardar cambios' : 'Guardar presupuesto'} onCancel={() => history.back()} initial={{ issueDate: isoDay(), validUntil: addDays(isoDay(), 30), irpfRate: 0, clientId: values.clientId, caseId: values.caseId, title: kase.data?.case.title, ...budget, lines: lines?.length ? lines : [blankLine()] }}
      fields={[{ name: 'clientId', label: 'Cliente', type: 'client', required: true, half: true, initialLabel: budget?.clientName ?? (c ? c.legalName ?? [c.firstName, c.lastName].filter(Boolean).join(' ') : undefined) }, { name: 'caseId', label: 'Expediente', type: 'case', half: true, initialLabel: budget?.caseReference ?? (kase.data ? `${kase.data.case.reference} ${kase.data.case.title}` : undefined) }, { name: 'title', label: 'Título', required: true }, { name: 'description', label: 'Alcance del encargo', type: 'textarea', rows: 3 }, { name: 'issueDate', label: 'Fecha', type: 'date', half: true }, { name: 'validUntil', label: 'Válido hasta', type: 'date', half: true }, { name: 'irpfRate', label: 'Retención IRPF (%)', type: 'number', min: 0, max: 100, step: '0.01', half: true }, { name: 'paymentTerms', label: 'Forma de pago', half: true }, { name: 'conditions', label: 'Condiciones', type: 'textarea', rows: 3 }]}
      onSubmit={async (v) => { const b = { ...v, irpfRate: v.irpfRate ?? 0, lines: cleanLines(v.lines) }; const r = budget ? await put<{ id: string }>('/api/budgets/' + budget.id, b) : await post<{ id: string }>('/api/budgets', b); toast('Presupuesto guardado'); refresh(); done(budget?.id ?? r.id) }}>
      {(v, set) => <LineEditor lines={v.lines} irpf={Number(v.irpfRate || 0)} onChange={(l) => set({ lines: l })} />}
    </Form>
  )
}

export const LinesTable = ({ lines }: { lines: (Values & { id: string })[] }) => <Table rows={lines} caption="Conceptos" columns={[{ key: 'description', label: 'Concepto', wide: true, render: (l) => <>{l.description}<small>{LINE[l.kind]}</small></> }, { key: 'quantity', label: 'Cantidad', num: true, render: (l) => Number(l.quantity).toLocaleString('es-ES') }, { key: 'unitPrice', label: 'Precio', num: true, render: (l) => money(l.unitPrice) }, { key: 'discountPct', label: 'Dto.', num: true, hide: 'sm', render: (l) => (Number(l.discountPct) ? `${Number(l.discountPct)} %` : '') }, { key: 'vatRate', label: 'IVA', num: true, hide: 'sm', render: (l) => (l.kind === 'SUPLIDO' ? 'Sin IVA' : `${Number(l.vatRate)} %`) }, { key: 'base', label: 'Importe', num: true, render: (l) => money(l.base) }]} />

export function BudgetDetail() {
  const { id } = useParams()
  const isNew = id === 'nuevo'
  const q = useApi<{ budget: Budget; lines: (Values & { id: string })[] }>(isNew ? null : '/api/budgets/' + id)
  const can = useCan()
  const go = useNavigate()
  const { run } = useAct()
  const [mode, setMode] = useState('')
  const back: [string, string] = ['/facturacion/presupuestos', 'Presupuestos']
  if (isNew) return <><PageHead title="Nuevo presupuesto" back={back} /><Panel><BudgetForm done={(x) => go('/facturacion/presupuestos/' + x, { replace: true })} /></Panel></>
  return (
    <Load q={q}>{({ budget: b, lines }) => {
      const w = can('billing.write')
      const jump = (path: string, to: string, text: string) => run(async () => { const r = await post<{ id: string }>(`/api/budgets/${id}/${path}`); go(to + r.id) }, text)
      return (
        <>
          <PageHead title={b.title} back={back} note={<>{b.number} <Badge code={b.status}>{BUDGET[b.status]}</Badge></>}>
            {w && b.status === 'BORRADOR' && <Button kind="primary" onClick={() => setMode('send')}>Enviar al cliente</Button>}
            {w && b.status === 'ENVIADO' && <Button kind="primary" onClick={() => setMode('decision')}>Registrar decisión</Button>}
            {w && b.status === 'ACEPTADO' && !b.invoiceId && <Button kind="primary" onClick={() => jump('invoice', '/facturacion/facturas/', 'Factura en borrador')}>Crear factura</Button>}
            {w && b.status === 'ACEPTADO' && !b.letterId && <Button onClick={() => jump('letter', '/facturacion/encargos?abrir=', 'Hoja de encargo preparada')}>Preparar hoja de encargo</Button>}
            <Menu label="Más acciones" kind="plain" items={[{ text: 'Descargar PDF', run: () => run(() => download(`/api/budgets/${id}/export?format=pdf`)) }, { text: 'Descargar Word', run: () => run(() => download(`/api/budgets/${id}/export?format=docx`)) }, w && b.status === 'BORRADOR' && { text: 'Editar', run: () => setMode('edit') }, w && { text: 'Duplicar', run: () => jump('duplicate', '/facturacion/presupuestos/', 'Presupuesto duplicado') }, w && b.status === 'BORRADOR' && { text: 'Enviar a la papelera', danger: true, run: () => setMode('delete') }]} />
          </PageHead>
          {mode === 'edit' ? <Panel><BudgetForm budget={b} lines={lines} done={() => setMode('')} /></Panel> : (
            <div className="cols main">
              <Panel title="Conceptos" flush><LinesTable lines={lines} /><div style={{ display: 'flex', justifyContent: 'flex-end', padding: '8px 18px 16px' }}><TotalsView t={{ subtotal: b.subtotal, vat: b.vatAmount, irpf: b.irpfAmount, irpfRate: b.irpfRate, disbursements: b.disbursements, total: b.total }} /></div></Panel>
              <Panel title="Datos"><Facts items={[['Cliente', can('clients.read') ? <Link to={'/clientes/' + b.clientId}>{b.clientName}</Link> : b.clientName], ['Expediente', b.caseId && <Link to={'/expedientes/' + b.caseId}><Ref>{b.caseReference}</Ref></Link>], ['Fecha', date(b.issueDate)], ['Válido hasta', date(b.validUntil)], ['Enviado', dateTime(b.sentAt)], ['Decisión', b.decidedAt && `${b.decidedByName}, ${dateTime(b.decidedAt)}`], ['Forma de pago', b.paymentTerms], ['Factura', b.invoiceId && <Link to={'/facturacion/facturas/' + b.invoiceId}>Abrir factura</Link>], ['Hoja de encargo', b.letterId && <Link to={'/facturacion/encargos?abrir=' + b.letterId}>Abrir hoja</Link>]]} />{b.description && <><h3 style={{ marginTop: 14 }}>Alcance</h3><p className="prose">{b.description}</p></>}{b.conditions && <><h3 style={{ marginTop: 14 }}>Condiciones</h3><p className="prose">{b.conditions}</p></>}</Panel>
            </div>
          )}
          {mode === 'send' && <Confirm title="Enviar presupuesto" action="Enviar" onClose={() => setMode('')} onConfirm={() => run(() => post(`/api/budgets/${id}/send`), 'Presupuesto enviado')}><p>{b.clientName} lo verá en su portal, si tiene acceso, y podrá aceptarlo. Después ya no se podrá editar.</p></Confirm>}
          {mode === 'decision' && <FormModal title="Registrar decisión del cliente" size="sm" initial={{ accept: 'si', by: b.clientName }} fields={[{ name: 'accept', label: 'El cliente', type: 'select', required: true, options: [['si', 'Acepta el presupuesto'], ['no', 'Lo rechaza']] }, { name: 'by', label: 'Quién lo comunica', required: true }]} submit="Registrar" done="Decisión registrada" onClose={() => setMode('')} onSubmit={(v) => post(`/api/budgets/${id}/decision`, { accept: v.accept === 'si', by: v.by })} />}
          {mode === 'delete' && <Confirm title="Enviar a la papelera" action="Enviar a la papelera" danger onClose={() => setMode('')} onConfirm={() => run(async () => { await del('/api/budgets/' + id); go('/facturacion/presupuestos') }, 'Presupuesto en la papelera')}><p>{b.number} {b.title}</p></Confirm>}
        </>
      )
    }}</Load>
  )
}

type Letter = { id: string; budgetId: string | null; budgetNumber: string | null; clientName: string; caseId: string | null; caseReference: string | null; title: string; body: string; status: string; signatureMode: string | null; signerName: string | null; signedAt: string | null; evidence: Record<string, unknown> | null; createdAt: string }
export function Letters() {
  const { values, set } = useFilters()
  const q = useApi<Letter[]>('/api/letters' + (values.caseId ? '?caseId=' + values.caseId : ''))
  const can = useCan()
  const { run } = useAct()
  const [edit, setEdit] = useState(false)
  const [send, setSend] = useState(false)
  const open = q.data?.find((l) => l.id === values.abrir)
  const close = () => { setEdit(false); set({ abrir: null }) }
  return (
    <>
      <PageHead title="Hojas de encargo" note="Se preparan desde un presupuesto aceptado." />
      <BillingTabs />
      <Panel flush><Load q={q}>{(l) => l.length === 0 ? <Empty title="Sin hojas de encargo">Acepte un presupuesto y elija «Preparar hoja de encargo».</Empty> : <Table rows={l} caption="Hojas de encargo" columns={[{ key: 'title', label: 'Hoja', wide: true, render: (x) => <><button className="link" onClick={() => set({ abrir: x.id })}>{x.title}</button><small>{x.clientName}</small></> }, { key: 'case', label: 'Expediente', hide: 'sm', render: (x) => x.caseId && <Link to={'/expedientes/' + x.caseId}><Ref>{x.caseReference}</Ref></Link> }, { key: 'status', label: 'Estado', render: (x) => <Badge code={x.status}>{LETTER[x.status]}</Badge> }, { key: 'signedAt', label: 'Firmada', hide: 'sm', render: (x) => date(x.signedAt) }, { key: 'createdAt', label: 'Creada', render: (x) => date(x.createdAt) }]} />}</Load></Panel>
      {open && <Dialog title={open.title} size="lg" onClose={close}>
        <div className="row between"><Badge code={open.status}>{LETTER[open.status]}</Badge><div className="row">{(['pdf', 'docx'] as const).map((f) => <Button key={f} small onClick={() => run(() => download(`/api/letters/${open.id}/export?format=${f}`))}>{f === 'pdf' ? 'Descargar PDF' : 'Descargar Word'}</Button>)}{can('billing.write') && open.status === 'BORRADOR' && !edit && <><Button small onClick={() => setEdit(true)}>Editar</Button><Button small kind="primary" onClick={() => setSend(true)}>Enviar a firmar</Button></>}</div></div>
        {open.signedAt && <Notice tone="green">{open.status === 'FIRMADA' ? 'Aceptada' : 'Respondida'} por {open.signerName} el {dateTime(open.signedAt)}. Aceptación simple registrada en el portal: no es una firma electrónica avanzada ni cualificada.</Notice>}
        {edit ? <Form initial={open} fields={[{ name: 'title', label: 'Título', required: true }, { name: 'body', label: 'Texto', type: 'textarea', rows: 18, required: true }]} submit="Guardar" onCancel={() => setEdit(false)} onSubmit={async (v) => { await run(() => put('/api/letters/' + open.id, { title: v.title, body: v.body }), 'Hoja de encargo guardada'); setEdit(false) }} /> : <p className="prose">{open.body}</p>}
        {send && <Confirm title="Enviar a firmar" action="Enviar" onClose={() => setSend(false)} onConfirm={() => run(() => post(`/api/letters/${open.id}/send`), 'Enviada al portal del cliente')}><p>{open.clientName} podrá leerla y aceptarla en su portal. Folio registra la aceptación, sin servicio de firma electrónica externo.</p></Confirm>}
      </Dialog>}
    </>
  )
}

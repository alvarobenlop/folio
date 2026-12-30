import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { del, download, post, upload } from '../lib/api'
import { date, isoDay, money } from '../lib/format'
import { useAct, useApi } from '../lib/hooks'
import { options, PAYMENT } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Confirm, Empty, Facts, Load, Menu, Notice, PageHead, Panel, Ref, Table } from '../ui'
import { Form, FormModal, type Values } from '../ui/form'
import { BillingTabs, InvoiceBadge, InvoiceForm, LinesTable, type Invoice } from './Billing'
import { TotalsView } from './lines'

type Payment = { id: string; amount: number; paidOn: string; method: string; reference: string | null; createdByName: string | null }

export function InvoiceDetail() {
  const { id } = useParams()
  const q = useApi<{ invoice: Invoice; lines: (Values & { id: string })[]; payments: Payment[] }>('/api/invoices/' + id)
  const can = useCan()
  const go = useNavigate()
  const { run } = useAct()
  const [mode, setMode] = useState('')
  const [key, setKey] = useState('')
  const close = () => setMode('')
  return (
    <Load q={q}>{({ invoice: i, lines, payments }) => {
      const draft = i.status === 'BORRADOR'
      const pending = Number(i.total) - Number(i.paidAmount)
      const open = ['EMITIDA', 'PARCIAL'].includes(i.status) && i.type === 'F1'
      return (
        <>
          <PageHead title={draft ? 'Factura en borrador' : `Factura ${i.fullNumber}`} back={['/facturacion', 'Facturación']} note={<InvoiceBadge i={i} />}>
            {draft && can('billing.issue') && <Button kind="primary" onClick={() => setMode('issue')}>Emitir factura</Button>}
            {draft && can('billing.write') && <Button onClick={() => setMode('edit')}>Editar</Button>}
            {open && can('billing.write') && <Button kind="primary" onClick={() => { setKey(crypto.randomUUID()); setMode('pay') }}>Registrar cobro</Button>}
            <Menu label="Más acciones" kind="plain" items={[{ text: 'Descargar PDF', run: () => run(() => download(`/api/invoices/${id}/export?format=pdf`)) }, { text: 'Descargar Word', run: () => run(() => download(`/api/invoices/${id}/export?format=docx`)) }, !draft && i.type === 'F1' && !i.rectifiedById && can('billing.issue') && { text: 'Rectificar', danger: true, run: () => setMode('rectify') }, draft && can('billing.write') && { text: 'Eliminar borrador', danger: true, run: () => setMode('delete') }]} />
          </PageHead>
          <div className="stack">
            {i.rectifiesId && <Notice>Rectifica la factura <Link to={'/facturacion/facturas/' + i.rectifiesId}>{i.rectifiesNumber}</Link>. {i.rectificationReason}</Notice>}
            {i.rectifiedById && <Notice tone="amber">Rectificada por <Link to={'/facturacion/facturas/' + i.rectifiedById}>{i.rectifiedByNumber ?? 'un borrador'}</Link>.</Notice>}
          </div>
          <div className="cols main" style={{ marginTop: 14 }}>
            <div className="stack wide">
              <Panel title="Conceptos" flush><LinesTable lines={lines} /><div style={{ display: 'flex', justifyContent: 'flex-end', padding: '8px 18px 16px' }}><TotalsView t={{ subtotal: i.subtotal, vat: i.vatAmount, irpf: i.irpfAmount, irpfRate: i.irpfRate, disbursements: i.disbursements, total: i.total }} /></div></Panel>
              {!draft && i.type === 'F1' && <Panel title="Cobros">{payments.length === 0 ? <p className="muted">Sin cobros registrados.</p> : <ul className="items">{payments.map((p) => <li key={p.id}><div>{PAYMENT[p.method]}<small>{date(p.paidOn)}{p.reference && `, ${p.reference}`}. {p.createdByName}</small></div><strong>{money(p.amount)}</strong></li>)}</ul>}<p style={{ marginTop: 12 }}>Pendiente: <strong>{money(open ? pending : 0)}</strong></p></Panel>}
            </div>
            <Panel title="Datos"><Facts items={[['Cliente', <Link key="client" to={'/clientes/' + i.clientId}>{i.customerName ?? i.clientName}</Link>], ['NIF', i.customerTaxId], ['Dirección', i.customerAddress], ['Expediente', i.caseId && <Link to={'/expedientes/' + i.caseId}><Ref>{i.caseReference}</Ref></Link>], ['Emitida', date(i.issueDate)], ['Vence', date(i.dueDate)], ['Forma de pago', i.paymentMethod && (PAYMENT[i.paymentMethod] ?? i.paymentMethod)], ['Emite', i.issuerName && `${i.issuerName}, ${i.issuerTaxId}`], ['Notas', i.notes]]} />
              {i.hash && <details style={{ marginTop: 14 }}><summary>Huella de integridad</summary><p className="token" style={{ marginTop: 8, fontSize: '.8rem' }}>{i.hash}</p><p className="muted">Encadena esta factura con la anterior para detectar cambios. Folio no envía registros a la AEAT ni acredita el cumplimiento de VERI*FACTU.</p></details>}</Panel>
          </div>
          {mode === 'edit' && <InvoiceForm invoice={i} lines={lines} onClose={close} />}
          {mode === 'issue' && <FormModal title="Emitir factura" size="sm" intro={<Notice tone="amber">Recibirá un número definitivo y no podrá modificarse. Para corregirla habrá que rectificarla.</Notice>} initial={{ issueDate: isoDay() }} fields={[{ name: 'issueDate', label: 'Fecha de emisión', type: 'date', required: true, max: isoDay() }]} submit={`Emitir por ${money(i.total)}`} done="Factura emitida" onClose={close} onSubmit={(v) => post(`/api/invoices/${id}/issue`, v)} />}
          {mode === 'pay' && <FormModal title="Registrar cobro" size="sm" initial={{ amount: pending.toFixed(2), paidOn: isoDay(), method: 'TRANSFERENCIA' }} fields={[{ name: 'amount', label: 'Importe (€)', type: 'number', min: 0.01, step: '0.01', required: true, hint: `Pendiente: ${money(pending)}` }, { name: 'paidOn', label: 'Fecha', type: 'date', required: true, max: isoDay() }, { name: 'method', label: 'Forma de pago', type: 'select', required: true, options: options(PAYMENT) }, { name: 'reference', label: 'Referencia' }]} submit="Registrar cobro" done="Cobro registrado" onClose={close} onSubmit={(v) => post(`/api/invoices/${id}/payments`, { ...v, idempotencyKey: key })} />}
          {mode === 'rectify' && <FormModal title="Rectificar factura" intro={<p>Se emitirá una factura rectificativa que anula los importes de {i.fullNumber}. La original se conserva.</p>} initial={{ type: 'R4' }} fields={[{ name: 'type', label: 'Tipo', type: 'select', required: true, options: [['R1', 'R1: error fundado en derecho o art. 80 LIVA'], ['R4', 'R4: resto de causas']] }, { name: 'reason', label: 'Motivo', type: 'textarea', rows: 3, required: true }]} submit="Emitir rectificativa" done="Factura rectificada" onClose={close} onSubmit={async (v) => { const r = await post<{ id: string }>(`/api/invoices/${id}/rectify`, v); go('/facturacion/facturas/' + r.id) }} />}
          {mode === 'delete' && <Confirm title="Eliminar borrador" action="Eliminar" danger onClose={close} onConfirm={() => run(async () => { await del('/api/invoices/' + id); go('/facturacion') }, 'Borrador eliminado')}><p>Las horas y gastos incluidos volverán a quedar por facturar.</p></Confirm>}
        </>
      )
    }}</Load>
  )
}

type Match = { row: number; date: string; concept: string; amount: number; invoiceId: string | null; invoiceNumber: string | null; clientName: string | null; pending: number | null; confidence: string | null; key: string }
export function Reconcile() {
  const [rows, setRows] = useState<(Match & { id: string })[] | null>(null)
  const [done, setDone] = useState<Set<string>>(new Set())
  const { run } = useAct()
  return (
    <>
      <PageHead title="Conciliación bancaria" note="Suba el extracto en CSV o Excel. Folio propone a qué factura corresponde cada ingreso y usted lo confirma." />
      <BillingTabs />
      <Panel title="Extracto"><Form fields={[{ name: 'file', label: 'Archivo', type: 'file', required: true, accept: '.csv,.xlsx', hint: 'Debe tener columnas de fecha, concepto e importe.' }]} submit="Buscar coincidencias" onSubmit={async (v) => { const r = await upload<Match[]>('/api/invoices/reconcile', { file: v.file }); setDone(new Set()); setRows(r.map((x) => ({ ...x, id: x.key }))) }} /></Panel>
      {rows && <div style={{ marginTop: 18 }}><Panel title="Ingresos encontrados" flush>{rows.length === 0 ? <Empty title="El extracto no tiene ingresos" /> : <Table rows={rows} caption="Ingresos" columns={[{ key: 'date', label: 'Fecha', render: (r) => date(r.date) }, { key: 'concept', label: 'Concepto', wide: true }, { key: 'amount', label: 'Importe', num: true, render: (r) => money(r.amount) }, { key: 'invoice', label: 'Factura propuesta', wide: true, render: (r) => (r.invoiceId ? <><Link to={'/facturacion/facturas/' + r.invoiceId}>{r.invoiceNumber}</Link><small>{r.clientName}. Pendiente {money(r.pending)}</small></> : <span className="muted">Sin coincidencia</span>) }, { key: 'confidence', label: 'Coincidencia', hide: 'sm', render: (r) => r.confidence && r.invoiceId && <Badge tone={r.confidence === 'ALTA' ? 'green' : 'amber'}>{r.confidence.charAt(0) + r.confidence.slice(1).toLowerCase()}</Badge> },
        { key: 'x', label: '', render: (r) => r.invoiceId && (done.has(r.key) ? <Badge tone="green">Cobro registrado</Badge> : <Button small onClick={async () => { const ok = await run(async () => { await post(`/api/invoices/${r.invoiceId}/payments`, { amount: r.amount, paidOn: r.date, method: 'TRANSFERENCIA', reference: r.concept.slice(0, 150), idempotencyKey: r.key }); return true }, 'Cobro registrado'); if (ok) setDone(new Set([...done, r.key])) }}>Confirmar cobro</Button>) }]} />}</Panel></div>}
    </>
  )
}

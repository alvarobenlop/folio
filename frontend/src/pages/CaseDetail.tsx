import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { ApiError, del, post, put } from '../lib/api'
import { date, dateTime, hours, money, time } from '../lib/format'
import { useAct, useApi, useCatalogs, type Page } from '../lib/hooks'
import { ACTIVITY, ACTIVITY_ALL, AUDIT, BUDGET, CHANNEL, DOC, FEE, INVOICE, JURISDICTION, LETTER, options, ORIGIN, PARTY, VISIBILITY } from '../lib/labels'
import { useCan } from '../lib/session'
import { Avatar, Badge, Button, Confirm, Dialog, Due, Empty, Facts, Load, Menu, Notice, PageHead, Panel, Ref, Table, Tabs } from '../ui'
import { FormModal, type Values } from '../ui/form'
import { AuditChanges } from './audit'
import { DeadlineForm, DeadlineTable, type Deadline } from './Deadlines'
import { DocumentDialog, type DocRow } from './Documents'
import { DraftForm, DraftList } from './AssistantTools'
import { ExpenseForm, InvoiceCaseForm, RetainerForm } from './Money'
import { NewThread, type Thread } from './Comms'
import { ConflictReview, NewActivity, NewAppointment, NewDocument, NewTask, NewTime, useCaseFields } from './quick'
import { TaskTable, type Task } from './Tasks'

type Case = Values & { id: string; reference: string; title: string; clientId: string; clientName: string; areaColor: string }
type Data = { case: Case; team: { id: string; name: string; color: string }[]; parties: Party[]; counts: { openTasks: number; openDeadlines: number; documents: number } }
type Party = { id: string; kind: string; name: string; taxId: string | null; email: string | null; phone: string | null; represents: string | null; notes: string | null }

export function CaseDetail() {
  const { id, tab = '' } = useParams()
  const q = useApi<Data>('/api/cases/' + id)
  const can = useCan()
  const go = useNavigate()
  const { run } = useAct()
  const [open, setOpen] = useState('')
  const close = () => setOpen('')
  const base = '/expedientes/' + id
  return (
    <Load q={q} rows={8}>{(d) => {
      const c = d.case
      const label = `${c.reference} ${c.title}`
      const content = can('cases.content')
      const props = { caseId: id!, caseLabel: label, onClose: close }
      const tabs: [string, string, number?][] = [[base, 'Resumen']]
      if (content) tabs.push([base + '/bitacora', 'Bitácora'])
      if (can('documents.read')) tabs.push([base + '/documentos', 'Documentación', d.counts.documents])
      if (can('deadlines.read')) tabs.push([base + '/plazos', 'Plazos', d.counts.openDeadlines])
      if (can('tasks.use')) tabs.push([base + '/tareas', 'Tareas', d.counts.openTasks])
      if (can('billing.read')) tabs.push([base + '/economia', 'Economía'])
      if (can('communications.use')) tabs.push([base + '/comunicaciones', 'Comunicaciones'])
      tabs.push([base + '/partes', 'Partes'])
      if (can('ai.use') && content) tabs.push([base + '/ia', 'IA'])
      if (content) tabs.push([base + '/auditoria', 'Auditoría'])
      return (
        <>
          <section className="cover" style={{ '--area': c.areaColor } as React.CSSProperties}>
            <PageHead title={c.title} back={['/expedientes', 'Expedientes']} note={<Ref color={c.areaColor}>{c.reference}</Ref>}>
              <Menu label="Añadir al expediente" kind="primary" items={[
                content && can('cases.write') && { text: 'Actuación', run: () => setOpen('activity') }, can('documents.write') && { text: 'Documento', run: () => setOpen('doc') }, can('deadlines.write') && { text: 'Plazo', run: () => setOpen('deadline') }, can('tasks.use') && { text: 'Tarea', run: () => setOpen('task') },
                can('calendar.use') && { text: 'Cita', run: () => setOpen('meet') }, can('time.write') && { text: 'Horas', run: () => setOpen('time') }, can('billing.write') && { text: 'Gasto o suplido', run: () => setOpen('expense') }, can('communications.use') && { text: 'Mensaje', run: () => setOpen('message') },
              ]}>Añadir</Menu>
              {can('cases.write') && <Button onClick={() => setOpen('status')}>Cambiar estado</Button>}
              <Menu label="Más acciones" kind="plain" items={[can('cases.write') && { text: 'Editar datos', run: () => setOpen('edit') }, can('cases.delete') && { text: 'Enviar a la papelera', danger: true, run: () => setOpen('delete') }]} />
            </PageHead>
            <div className="cover-meta">
              <span><span>Cliente</span>{can('clients.read') ? <Link to={'/clientes/' + c.clientId}>{c.clientName}</Link> : c.clientName}</span>
              <span><span>Área</span>{c.areaName}</span><Badge code={c.statusCategory}>{c.statusName}</Badge>
              {c.courtNumber && <span><span>Autos</span>{c.courtNumber}</span>}{c.court && <span><span>Órgano</span>{c.court}</span>}
              <span><span>Lleva el asunto</span>{c.responsibleName}</span>
            </div>
          </section>
          <Tabs label="Expediente" items={tabs} />
          {tab === '' && <Summary d={d} />}
          {tab === 'bitacora' && <Log id={id!} />}
          {tab === 'documentos' && <Docs id={id!} add={() => setOpen('doc')} />}
          {tab === 'plazos' && <CaseDeadlines id={id!} label={label} add={() => setOpen('deadline')} />}
          {tab === 'tareas' && <CaseTasks id={id!} add={() => setOpen('task')} />}
          {tab === 'economia' && <Economy id={id!} label={label} clientId={c.clientId} />}
          {tab === 'comunicaciones' && <Threads id={id!} add={() => setOpen('message')} />}
          {tab === 'partes' && <Parties id={id!} parties={d.parties} />}
          {tab === 'ia' && <CaseAi id={id!} label={label} />}
          {tab === 'auditoria' && <CaseAudit id={id!} />}

          {open === 'activity' && <NewActivity caseId={id!} onClose={close} />}
          {open === 'doc' && <NewDocument {...props} />}
          {open === 'deadline' && <DeadlineForm {...props} />}
          {open === 'task' && <NewTask {...props} />}
          {open === 'meet' && <NewAppointment {...props} />}
          {open === 'time' && <NewTime {...props} />}
          {open === 'expense' && <ExpenseForm {...props} />}
          {open === 'message' && <NewThread caseId={id!} caseLabel={label} clientId={c.clientId} clientLabel={c.clientName} onClose={close} />}
          {open === 'edit' && <EditCase c={c} team={d.team.map((t) => t.id)} onClose={close} />}
          {open === 'status' && <ChangeStatus id={id!} current={c.statusId} onClose={close} />}
          {open === 'delete' && <Confirm title="Enviar expediente a la papelera" action="Enviar a la papelera" danger onClose={close} onConfirm={() => run(async () => { await del('/api/cases/' + id); go('/expedientes') }, 'Expediente en la papelera')}><p>{label} dejará de aparecer en las listas. Podrá recuperarse desde Administración.</p></Confirm>}
        </>
      )
    }}</Load>
  )
}

export function ChangeStatus({ id, current, onClose }: { id: string; current: string; onClose: () => void }) {
  const catalogs = useCatalogs()
  const [pending, setPending] = useState(false)
  return <FormModal title="Cambiar estado" size="sm" initial={{ statusId: current }} submit="Cambiar estado" done="Estado actualizado" onClose={onClose}
    fields={[{ name: 'statusId', label: 'Estado', type: 'select', required: true, options: catalogs?.statuses.filter((s) => s.active).map((s) => [s.id, s.name]) ?? [] }, { name: 'note', label: 'Nota', type: 'textarea', rows: 2 },
      { name: 'confirmed', label: 'Cerrarlo de todos modos', type: 'checkbox', show: () => pending, hint: 'Los asuntos abiertos no se borran ni se cancelan. Queda anotado en el historial.' }]}
    onSubmit={async (v) => {
      try { return await post(`/api/cases/${id}/status`, v) } catch (e) {
        if (e instanceof ApiError && e.code === 'PENDIENTES') setPending(true)
        throw e
      }
    }} />
}

function EditCase({ c, team, onClose }: { c: Case; team: string[]; onClose: () => void }) {
  const fields = useCaseFields({ clientLabel: c.clientName })
  return <FormModal title="Editar expediente" size="lg" submit="Guardar cambios" done="Expediente actualizado" onClose={onClose} initial={{ ...c, collaboratorIds: team.filter((t) => t !== c.responsibleId) }}
    fields={[...fields.filter((f) => f.name !== 'clientId'), { name: 'portalStatus', label: 'Situación que lee el cliente', show: (v) => v.portalVisible, hint: 'Si lo deja vacío verá «En estudio», «En curso» o «Cerrado».' }, { name: 'jurisdiction', label: 'Orden jurisdiccional', type: 'select', options: options(JURISDICTION), half: true }, { name: 'phase', label: 'Fase', half: true }, { name: 'notes', label: 'Notas internas', type: 'textarea', rows: 3 }]} onSubmit={(v) => put('/api/cases/' + c.id, v)} />
}

function Summary({ d }: { d: Data }) {
  const c = d.case
  const can = useCan()
  const deadlines = useApi<Page<Deadline>>(can('deadlines.read') ? `/api/deadlines?caseId=${c.id}&status=ACTIVOS&size=5` : null)
  const history = useApi<{ fromStatus: string | null; toStatus: string; note: string | null; changedAt: string; changedBy: string | null }[]>(`/api/cases/${c.id}/status-history`)
  const last = useApi<Activity[]>(can('cases.content') ? `/api/cases/${c.id}/activities` : null)
  return (
    <div className="cols main">
      <div className="stack wide">
        {(c.description || c.notes) && <Panel title="Descripción"><p className="prose">{c.description}</p>{c.notes && <><h3 style={{ marginTop: 12 }}>Notas internas</h3><p className="prose">{c.notes}</p></>}</Panel>}
        <Panel title="Datos del asunto"><Facts items={[['Procedimiento', c.procedureType], ['Orden jurisdiccional', c.jurisdiction && (JURISDICTION[c.jurisdiction] ?? c.jurisdiction)], ['Fase', c.phase], ['Órgano judicial', c.court], ['Partido judicial', c.judicialDistrict], ['Autos', c.courtNumber], ['NIG', c.nig], ['Apertura', date(c.openedOn)], ['Cierre', date(c.closedOn)], ['Honorarios', c.feeType && `${FEE[c.feeType]}${c.agreedFee ? `, ${money(c.agreedFee)}` : ''}`], ['Portal del cliente', c.portalVisible ? `Visible${c.portalStatus ? `: ${c.portalStatus}` : ''}` : 'No visible']]} /></Panel>
        {last.data && last.data.length > 0 && <Panel title="Últimas actuaciones" actions={<Link to={`/expedientes/${c.id}/bitacora`}>Bitácora</Link>}><ul className="items">{last.data.slice(0, 5).map((a) => <li key={a.id}><div>{a.title}<small>{ACTIVITY_ALL[a.type]}, {a.userName}</small></div><small>{date(a.occurredAt)}</small></li>)}</ul></Panel>}
      </div>
      <div className="stack wide">
        {deadlines.data && <Panel title="Próximos plazos">{deadlines.data.items.length === 0 ? <p className="muted">Sin plazos abiertos.</p> : <ul className="items">{deadlines.data.items.map((x) => <li key={x.id}><div>{x.title}{x.status === 'PROPUESTO' && <small><Badge code="PROPUESTO">Sin confirmar</Badge></small>}</div><Due day={x.dueOn} /></li>)}</ul>}</Panel>}
        <Panel title="Equipo"><ul className="stack">{d.team.map((t) => <li key={t.id} className="row"><Avatar name={t.name} color={t.color} />{t.name}{t.id === c.responsibleId && <span className="muted">Responsable</span>}</li>)}</ul></Panel>
        <Panel title="Recorrido"><Load q={history} rows={2}>{(l) => <ul className="items">{l.map((h, i) => <li key={i}><div>{h.toStatus}{h.note && <small>{h.note}</small>}</div><small>{date(h.changedAt)}</small></li>)}</ul>}</Load></Panel>
      </div>
    </div>
  )
}

type Activity = { id: string; type: string; occurredAt: string; title: string; description: string | null; userName: string; visibility: string; origin: string; documents: string[]; documentIds: string[] }
function Log({ id }: { id: string }) {
  const [type, setType] = useState('')
  const q = useApi<Activity[]>(`/api/cases/${id}/activities${type ? '?type=' + type : ''}`)
  const can = useCan()
  const { run } = useAct()
  const [edit, setEdit] = useState<Activity | null | 'new'>(null)
  const [remove, setRemove] = useState<Activity | null>(null)
  const [doc, setDoc] = useState('')
  return (
    <Panel title="Bitácora" actions={<><select aria-label="Tipo de actuación" value={type} onChange={(e) => setType(e.target.value)} style={{ width: 'auto' }}><option value="">Todas</option>{options(ACTIVITY).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>{can('cases.write') && <Button onClick={() => setEdit('new')}>Registrar actuación</Button>}</>}>
      <Load q={q}>{(l) => l.length === 0 ? <Empty title={type ? 'Ninguna actuación de este tipo' : 'La bitácora está vacía'}>Registre llamadas, escritos y gestiones para que todo el equipo siga el asunto.</Empty> : (
        <ol className="timeline">{l.map((a) => (
          <li key={a.id}>
            <time dateTime={a.occurredAt}>{date(a.occurredAt)}<br />{time(a.occurredAt)}</time>
            <div className="stack" style={{ gap: 4 }}>
              <div className="row"><strong>{a.title}</strong><Badge>{ACTIVITY_ALL[a.type]}</Badge>{a.visibility === 'CLIENTE' && <Badge tone="blue">Visible para el cliente</Badge>}{a.origin !== 'WEB' && <Badge>{ORIGIN[a.origin] ?? a.origin}</Badge>}</div>
              {a.description && <p className="prose">{a.description}</p>}
              {a.documents.length > 0 && <div className="row">{a.documents.map((n, i) => <button key={a.documentIds[i]} className="link" onClick={() => setDoc(a.documentIds[i])}>{n}</button>)}</div>}
              <small className="muted">{a.userName}</small>
            </div>
            {can('cases.write') ? <Menu label={'Acciones de ' + a.title} items={[{ text: 'Editar', run: () => setEdit(a) }, { text: 'Enviar a la papelera', danger: true, run: () => setRemove(a) }]} /> : <span />}
          </li>
        ))}</ol>
      )}</Load>
      {edit && <NewActivity caseId={id} activity={edit === 'new' ? undefined : { ...edit, caseId: id, client: edit.visibility === 'CLIENTE' }} onClose={() => setEdit(null)} />}
      {remove && <Confirm title="Quitar actuación" action="Enviar a la papelera" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/activities/' + remove.id), 'Actuación en la papelera')}><p>{remove.title}</p></Confirm>}
      {doc && <DocumentDialog id={doc} onClose={() => setDoc('')} />}
    </Panel>
  )
}

function Docs({ id, add }: { id: string; add: () => void }) {
  const q = useApi<Page<DocRow>>(`/api/documents?caseId=${id}&size=100`)
  const can = useCan()
  const [doc, setDoc] = useState('')
  const button = can('documents.write') && <Button onClick={add}>Subir documentos</Button>
  return (
    <Panel title="Documentación" actions={button} flush>
      <Load q={q}>{(p) => p.items.length === 0 ? <Empty title="Sin documentos" action={button} /> : <Table rows={p.items} caption="Documentos del expediente" columns={[
        { key: 'name', label: 'Documento', wide: true, render: (d) => <button className="link" onClick={() => setDoc(d.id)}>{d.name}</button> }, { key: 'category', label: 'Tipo', hide: 'sm', render: (d) => DOC[d.category] },
        { key: 'visibility', label: 'Quién lo ve', render: (d) => <Badge code={d.visibility}>{VISIBILITY[d.visibility]}</Badge> }, { key: 'createdAt', label: 'Añadido', hide: 'sm', render: (d) => <>{date(d.createdAt)}<small>{d.createdByName}</small></> },
      ]} />}</Load>
      {doc && <DocumentDialog id={doc} onClose={() => setDoc('')} />}
    </Panel>
  )
}

function CaseDeadlines({ id, label, add }: { id: string; label: string; add: () => void }) {
  const q = useApi<Page<Deadline>>(`/api/deadlines?caseId=${id}&size=100`)
  const can = useCan()
  const button = can('deadlines.write') && <Button onClick={add}>Añadir plazo</Button>
  return <Panel title="Plazos" actions={button} flush><Load q={q}>{(p) => p.items.length === 0 ? <Empty title="Sin plazos" action={button}>Calcúlelos con una regla procesal o escriba la fecha que fijó el órgano.</Empty> : <DeadlineTable rows={p.items} inCase={label} />}</Load></Panel>
}

function CaseTasks({ id, add }: { id: string; add: () => void }) {
  const q = useApi<Page<Task>>(`/api/tasks?caseId=${id}&size=100`)
  return <Panel title="Tareas" actions={<Button onClick={add}>Añadir tarea</Button>} flush><Load q={q}>{(p) => p.items.length === 0 ? <Empty title="Sin tareas" action={<Button onClick={add}>Añadir tarea</Button>} /> : <TaskTable rows={p.items} inCase />}</Load></Panel>
}

function Threads({ id, add }: { id: string; add: () => void }) {
  const q = useApi<Page<Thread>>(`/api/threads?caseId=${id}&size=50`)
  return <Panel title="Comunicaciones" actions={<Button onClick={add}>Nuevo mensaje</Button>}><Load q={q}>{(p) => p.items.length === 0 ? <Empty title="Sin mensajes en este expediente" /> : <ul className="items">{p.items.map((t) => <li key={t.id}><div><Link to={'/comunicaciones/' + t.id}>{t.subject}</Link><small>{CHANNEL[t.channel]}. {t.lastBody}</small></div><div className="row" style={{ flexWrap: 'nowrap' }}>{t.awaitingReply && <Badge tone="amber">Sin responder</Badge>}{t.drafts > 0 && <Badge>Con borrador</Badge>}<small>{date(t.lastMessageAt)}</small></div></li>)}</ul>}</Load></Panel>
}

type Added = { conflict?: { id: string; status: string } } | undefined
function Parties({ id, parties }: { id: string; parties: Party[] }) {
  const can = useCan()
  const { run } = useAct()
  const [edit, setEdit] = useState<Values | null>(null)
  const [conflict, setConflict] = useState('')
  const [remove, setRemove] = useState<Party | null>(null)
  const add = can('cases.write') && <Button onClick={() => setEdit({ kind: 'CONTRARIO' })}>Añadir parte</Button>
  return (
    <Panel title="Partes e intervinientes" actions={add} flush>
      {parties.length === 0 ? <Empty title="Sin partes registradas" action={add} /> : <Table rows={parties} caption="Partes" columns={[
        { key: 'name', label: 'Nombre', wide: true, render: (p) => <>{p.name}{p.taxId && <small>{p.taxId}</small>}</> }, { key: 'kind', label: 'Posición', render: (p) => <>{PARTY[p.kind]}{p.represents && <small>Representa a {p.represents}</small>}</> }, { key: 'email', label: 'Contacto', hide: 'sm', render: (p) => <>{p.phone}<small>{p.email}</small></> }, { key: 'notes', label: 'Notas', hide: 'md' },
        { key: 'x', label: '', render: (p) => can('cases.write') && <Menu label={'Acciones de ' + p.name} items={[{ text: 'Editar', run: () => setEdit(p) }, { text: 'Quitar', danger: true, run: () => setRemove(p) }]} /> },
      ]} />}
      {edit && <FormModal title={edit.id ? 'Editar parte' : 'Añadir parte'} initial={edit} submit="Guardar" done="Parte guardada" onClose={() => setEdit(null)}
        fields={[{ name: 'kind', label: 'Posición', type: 'select', options: options(PARTY), required: true, half: true }, { name: 'taxId', label: 'NIF', half: true }, { name: 'name', label: 'Nombre o razón social', required: true }, { name: 'email', label: 'Correo', type: 'email', half: true }, { name: 'phone', label: 'Teléfono', type: 'tel', half: true }, { name: 'represents', label: 'Representa a', show: (v) => ['PROCURADOR', 'ABOGADO_CONTRARIO', 'REPRESENTANTE'].includes(v.kind) }, { name: 'notes', label: 'Notas', type: 'textarea', rows: 2 }]}
        onSubmit={async (v) => { const r = await (edit.id ? put<Added>(`/api/cases/${id}/parties/${edit.id}`, v) : post<Added>(`/api/cases/${id}/parties`, v)); if (r?.conflict?.status === 'PENDIENTE') setConflict(r.conflict.id); return r }} />}
      {conflict && <ConflictReview id={conflict} onClose={() => setConflict('')} />}
      {remove && <Confirm title="Quitar parte" action="Quitar" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del(`/api/cases/${id}/parties/${remove.id}`), 'Parte quitada')}><p>{remove.name}</p></Confirm>}
    </Panel>
  )
}

type Eco = { feeType: string | null; agreedFee: number | null; budgeted: number; invoicedBase: number; invoiced: number; collected: number; outstanding: number; minutes: number; timePending: number; expenses: number; disbursements: number; expensesPending: number; retainerBalance: number }
function Economy({ id, label, clientId }: { id: string; label: string; clientId: string }) {
  const q = useApi<Eco>(`/api/cases/${id}/economy`)
  const invoices = useApi<Page<Values & { id: string }>>(`/api/invoices?caseId=${id}&size=50`)
  const budgets = useApi<Page<Values & { id: string }>>(`/api/budgets?caseId=${id}&size=50`)
  const letters = useApi<(Values & { id: string })[]>(`/api/letters?caseId=${id}`)
  const retainers = useApi<(Values & { id: string })[]>(`/api/retainers?caseId=${id}`)
  const can = useCan()
  const [open, setOpen] = useState('')
  const write = can('billing.write')
  return (
    <>
      <Load q={q} rows={2}>{(e) => <div className="figures">{([['Presupuestado', e.budgeted], ['Facturado', e.invoiced], ['Cobrado', e.collected], ['Pendiente de cobro', e.outstanding], ['Provisión disponible', e.retainerBalance]] as [string, number][]).map(([k, v]) => <div key={k}><b>{money(v)}</b><span>{k}</span></div>)}</div>}</Load>
      <div className="cols">
        <Panel title="Por facturar" actions={write && <Button kind="primary" onClick={() => setOpen('invoice')}>Preparar factura</Button>}>
          <Load q={q} rows={2}>{(e) => <><Facts items={[['Honorarios', e.feeType ? `${FEE[e.feeType]}${e.agreedFee ? `, ${money(e.agreedFee)}` : ''}` : 'Sin acordar'], ['Tiempo dedicado', hours(e.minutes)], ['Horas por facturar', money(e.timePending)], ['Gastos', money(e.expenses)], ['Suplidos', money(e.disbursements)], ['Gastos y suplidos por facturar', money(e.expensesPending)]]} /><div className="row" style={{ marginTop: 14 }}><Link to={'/facturacion/horas?caseId=' + id}>Ver horas</Link><Link to={'/facturacion/gastos?caseId=' + id}>Ver gastos</Link></div></>}</Load>
        </Panel>
        <Panel title="Facturas"><Load q={invoices} rows={2}>{(p) => p.items.length === 0 ? <p className="muted">Sin facturas.</p> : <ul className="items">{p.items.map((i) => <li key={i.id}><div><Link to={'/facturacion/facturas/' + i.id}>{i.fullNumber ?? 'Borrador'}</Link><small>{i.issueDate ? date(i.issueDate) : 'Sin emitir'}</small></div><div className="row"><Badge code={i.overdue ? 'VENCIDO' : i.status}>{i.overdue ? 'Vencida' : INVOICE[i.status]}</Badge><strong>{money(i.total)}</strong></div></li>)}</ul>}</Load></Panel>
        <Panel title="Presupuestos y encargo" actions={write && <Link className="btn small" to={`/facturacion/presupuestos/nuevo?caseId=${id}&clientId=${clientId}`}>Nuevo presupuesto</Link>}>
          <Load q={budgets} rows={2}>{(p) => p.items.length === 0 ? <p className="muted">Sin presupuestos.</p> : <ul className="items">{p.items.map((b) => <li key={b.id}><div><Link to={'/facturacion/presupuestos/' + b.id}>{b.number}</Link><small>{b.title}</small></div><div className="row"><Badge code={b.status}>{BUDGET[b.status]}</Badge><strong>{money(b.total)}</strong></div></li>)}</ul>}</Load>
          {!!letters.data?.length && <ul className="items" style={{ marginTop: 12 }}>{letters.data.map((l) => <li key={l.id}><Link to={'/facturacion/encargos?abrir=' + l.id}>{l.title}</Link><Badge code={l.status}>{LETTER[l.status]}</Badge></li>)}</ul>}
        </Panel>
        <Panel title="Provisiones de fondos" actions={write && <Button small onClick={() => setOpen('retainer')}>Solicitar</Button>}>
          <Load q={retainers} rows={2}>{(l) => l.length === 0 ? <p className="muted">Sin provisiones. Son dinero del cliente: no cuentan como ingreso.</p> : <ul className="items">{l.map((r) => <li key={r.id}><div><Link to={'/facturacion/provisiones?abrir=' + r.id}>{r.concept}</Link><small>Solicitada {money(r.requestedAmount)}, recibida {money(r.received)}</small></div><div><strong>{money(r.balance)}</strong><small>disponible</small></div></li>)}</ul>}</Load>
        </Panel>
      </div>
      {open === 'invoice' && <InvoiceCaseForm caseId={id} onClose={() => setOpen('')} />}
      {open === 'retainer' && <RetainerForm caseId={id} caseLabel={label} onClose={() => setOpen('')} />}
    </>
  )
}

type AiSummary = { facts: { text: string; origin: string; documentId: string | null; page: number | null }[]; provider: string; generatedAt: string; interpretation: string | null }
function CaseAi({ id, label }: { id: string; label: string }) {
  const [summary, setSummary] = useState<AiSummary>()
  const [draft, setDraft] = useState(false)
  const [doc, setDoc] = useState('')
  const { run, busy } = useAct()
  const make = async () => { const r = await run(() => post<AiSummary>(`/api/ai/cases/${id}/summary`)); if (r) setSummary(r) }
  return (
    <div className="stack wide">
      <Panel title="Resumen del expediente" actions={<Button kind="primary" busy={busy} onClick={make}>{summary ? 'Actualizar resumen' : 'Preparar resumen'}</Button>}>
        {!summary ? <p className="muted">Reúne lo que consta en el expediente y dice de dónde sale cada dato.</p> : (
          <div className="stack wide">
            <div><h3>Hechos documentados</h3><ul className="items" style={{ marginTop: 8 }}>{summary.facts.map((f, i) => <li key={i}><div>{f.text}<small>{f.documentId ? <button className="link" onClick={() => setDoc(f.documentId!)}>{f.origin}</button> : f.origin}</small></div></li>)}</ul></div>
            <div><h3>Interpretación de la IA</h3>{summary.interpretation ? <Notice tone="amber"><p className="prose">{summary.interpretation}</p><small>Escrita por un modelo. Compruébela antes de usarla.</small></Notice> : <p className="muted">No hay un modelo generativo activo: solo se muestran datos que constan en el expediente.</p>}</div>
            <small className="muted">Preparado el {dateTime(summary.generatedAt)}</small>
          </div>
        )}
      </Panel>
      <div className="row"><Link className="btn" to={`/asistente?caseId=${id}`}>Preguntar sobre este expediente</Link></div>
      <Panel title="Borradores" actions={<Button onClick={() => setDraft(true)}>Redactar borrador</Button>}><DraftList caseId={id} /></Panel>
      {draft && <DraftForm caseId={id} caseLabel={label} onClose={() => setDraft(false)} />}
      {doc && <DocumentDialog id={doc} onClose={() => setDoc('')} />}
    </div>
  )
}

function CaseAudit({ id }: { id: string }) {
  const q = useApi<{ id: number; at: string; userName: string | null; action: string; entityType: string; summary: string; changes: unknown; origin: string }[]>(`/api/cases/${id}/audit`)
  const [open, setOpen] = useState<unknown>(null)
  return (
    <Panel title="Auditoría" flush>
      <Load q={q}>{(l) => <Table rows={l} caption="Cambios del expediente" columns={[{ key: 'at', label: 'Fecha', render: (a) => dateTime(a.at) }, { key: 'summary', label: 'Qué ocurrió', wide: true, render: (a) => <>{a.summary}<small>{AUDIT[a.action] ?? a.action}</small></> }, { key: 'userName', label: 'Quién', render: (a) => <>{a.userName ?? 'Sistema'}{a.origin !== 'WEB' && <small>{ORIGIN[a.origin] ?? a.origin}</small>}</> }, { key: 'x', label: '', render: (a) => !!a.changes && <button className="link" onClick={() => setOpen(a.changes)}>Ver cambios</button> }]} />}</Load>
      {open !== null && <Dialog title="Cambios" onClose={() => setOpen(null)}><AuditChanges changes={open} /></Dialog>}
    </Panel>
  )
}

import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { del, download, post, put } from '../lib/api'
import { date, dateTime, money } from '../lib/format'
import { useAct, useApi, useFilters, useStaff, type Page } from '../lib/hooks'
import { BUDGET, CLIENT_KIND, CLIENT_STATUS, COMM, CONFLICT, CONTACT_KIND, LEAD, options } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Due, Empty, Facts, FilterSelect, Filters, List, Load, Menu, PageHead, Pager, Panel, Ref, SearchBox, Table, Tabs } from '../ui'
import { Form, FormModal, type Field, type Values } from '../ui/form'
import { ConflictReview, EditClient, NewCase, NewClient, NewDocument, type ConflictCheck } from './quick'

export function ClientTabs() {
  const can = useCan()
  return <Tabs label="Clientes" items={[['/clientes', 'Clientes'], ['/clientes/contactos', 'Contactos'], ...(can('leads.manage') ? [['/clientes/potenciales', 'Potenciales'] as [string, string]] : []), ...(can('conflicts.decide') ? [['/clientes/conflictos', 'Conflictos de intereses'] as [string, string]] : [])]} />
}

type ClientRow = { id: string; kind: string; displayName: string; taxId: string | null; email: string | null; phone: string | null; city: string | null; status: string; responsibleName: string | null; since: string; openCases: number }
export function Clients() {
  const { query } = useFilters()
  const q = useApi<Page<ClientRow>>('/api/clients' + query(), { keep: true })
  const staff = useStaff()
  const can = useCan()
  const [create, setCreate] = useState(false)
  const add = can('clients.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Nuevo cliente</Button>
  return (
    <>
      <PageHead title="Clientes">{add}</PageHead>
      <ClientTabs />
      <Filters><SearchBox placeholder="Nombre, NIF, correo o teléfono" /><FilterSelect name="kind" label="Tipo" options={options(CLIENT_KIND)} /><FilterSelect name="status" label="Estado" options={options(CLIENT_STATUS)} /><FilterSelect name="responsibleId" label="Responsable" options={staff.map((s) => [s.id, s.name])} /></Filters>
      <Panel flush><List q={q} caption="Clientes" empty={<Empty title="Todavía no hay clientes" action={add}>Cree el primero o importe su lista desde Administración.</Empty>} columns={[
        { key: 'displayName', label: 'Cliente', sort: 'displayName', wide: true, render: (c) => <><Link to={'/clientes/' + c.id}>{c.displayName}</Link><small>{CLIENT_KIND[c.kind]}</small></> }, { key: 'taxId', label: 'NIF', sort: 'taxId', hide: 'sm' },
        { key: 'email', label: 'Contacto', hide: 'md', render: (c) => <>{c.phone}<small>{c.email}</small></> }, { key: 'city', label: 'Ciudad', sort: 'city', hide: 'md' }, { key: 'responsibleName', label: 'Responsable', hide: 'sm' }, { key: 'openCases', label: 'Asuntos abiertos', num: true },
        { key: 'since', label: 'Cliente desde', sort: 'since', hide: 'md', render: (c) => date(c.since) }, { key: 'status', label: 'Estado', sort: 'status', hide: 'sm', render: (c) => <Badge code={c.status}>{CLIENT_STATUS[c.status]}</Badge> },
      ]} /></Panel>
      {create && <NewClient onClose={() => setCreate(false)} />}
    </>
  )
}

const TIMELINE: Record<string, (id: string) => string> = { EXPEDIENTE: (id) => '/expedientes/' + id, ACTUACION: (id) => `/expedientes/${id}/bitacora`, FACTURA: (id) => '/facturacion/facturas/' + id, COMUNICACION: (id) => '/comunicaciones/' + id }
type CaseRow = { id: string; reference: string; title: string; areaColor: string; areaName: string; statusName: string; nextDeadline: string | null }

export function ClientDetail() {
  const { id } = useParams()
  const q = useApi<Values>('/api/clients/' + id)
  const can = useCan()
  const go = useNavigate()
  const { run } = useAct()
  const [open, setOpen] = useState('')
  const cases = useApi<Page<CaseRow>>(can('cases.read') ? `/api/cases?clientId=${id}&size=50` : null)
  const contacts = useApi<Page<Contact>>(`/api/contacts?clientId=${id}&size=50`)
  const docs = useApi<Page<{ id: string; name: string; createdAt: string; caseReference: string | null }>>(can('documents.read') ? `/api/documents?clientId=${id}&size=8` : null)
  const invoices = useApi<Page<Values & { id: string }>>(can('billing.read') ? `/api/invoices?clientId=${id}&size=50` : null)
  const tasks = useApi<Page<{ id: string; title: string; dueOn: string | null; caseReference: string | null }>>(can('tasks.use') ? `/api/tasks?clientId=${id}&status=ABIERTAS&size=8` : null)
  const budgets = useApi<Page<{ id: string; number: string; title: string; status: string; total: number }>>(can('billing.read') ? `/api/budgets?clientId=${id}&size=5` : null)
  const retainers = useApi<{ id: string; concept: string; caseReference: string; balance: number }[]>(can('billing.read') ? `/api/retainers?clientId=${id}` : null)
  const time = useApi<{ kind: string; refId: string; at: string; title: string; detail: string | null }[]>(`/api/clients/${id}/timeline`)
  const close = () => setOpen('')
  return (
    <Load q={q}>{(c) => {
      const name: string = c.legalName ?? [c.firstName, c.lastName].filter(Boolean).join(' ')
      const debt = invoices.data?.items.filter((i) => ['EMITIDA', 'PARCIAL'].includes(i.status) && i.type === 'F1').reduce((a, i) => a + Number(i.total) - Number(i.paidAmount), 0)
      return (
        <>
          <PageHead title={name} back={['/clientes', 'Clientes']} note={<>{CLIENT_KIND[c.kind]} <Badge code={c.status}>{CLIENT_STATUS[c.status]}</Badge></>}>
            {can('cases.write') && <Button kind="primary" onClick={() => setOpen('case')}>Abrir expediente</Button>}
            {can('clients.write') && <Button onClick={() => setOpen('edit')}>Editar</Button>}
            <Menu label="Más acciones" kind="plain" items={[can('clients.write') && { text: 'Dar acceso al portal', run: () => setOpen('portal') }, can('documents.write') && { text: 'Subir documento', run: () => setOpen('doc') }, can('exports.run') && { text: 'Exportar todos sus datos', run: () => run(() => download('/api/exports/full?clientId=' + id), 'Exportación preparada') }, can('clients.delete') && { text: 'Enviar a la papelera', danger: true, run: () => setOpen('delete') }]} />
          </PageHead>
          <div className="cols main">
            <div className="stack wide">
              <Panel title="Expedientes"><Load q={cases}>{(p) => p.items.length === 0 ? <Empty title="Sin expedientes que pueda ver" /> : <ul className="items">{p.items.map((k) => <li key={k.id}><div><Link to={'/expedientes/' + k.id}>{k.title}</Link><small>{k.areaName}, {k.statusName.toLowerCase()}</small></div><div className="row" style={{ flexWrap: 'nowrap' }}>{k.nextDeadline && <Due day={k.nextDeadline} />}<Ref color={k.areaColor}>{k.reference}</Ref></div></li>)}</ul>}</Load></Panel>
              <Panel title="Cronología"><Load q={time}>{(l) => l.length === 0 ? <p className="muted">Sin actividad todavía.</p> : <ul className="items">{l.slice(0, 25).map((x, i) => <li key={i}><div><Link to={TIMELINE[x.kind](x.refId)}>{x.title}</Link><small>{x.detail}</small></div><small>{dateTime(x.at)}</small></li>)}</ul>}</Load></Panel>
            </div>
            <div className="stack wide">
              <Panel title="Datos"><Facts items={[['NIF', c.taxId], ['Correo', c.email && <a href={'mailto:' + c.email}>{c.email}</a>], ['Teléfono', c.phone && <a href={'tel:' + c.phone}>{c.phone}</a>], ['Dirección', [c.address, c.postalCode, c.city].filter(Boolean).join(', ')], ['Cliente desde', date(c.since)], ['Origen', c.source], ['Prefiere', COMM[c.commPreference]], ['Informado de privacidad', c.privacyInformedAt ? date(c.privacyInformedAt) : 'Sin registrar'], ['Notas internas', c.notes]]} /></Panel>
              {debt !== undefined && <Panel title="Facturación" actions={<Link to={'/facturacion?clientId=' + id}>Ver facturas</Link>}><p><strong>{money(debt)}</strong> pendientes de cobro</p></Panel>}
              {tasks.data && tasks.data.items.length > 0 && <Panel title="Tareas pendientes"><ul className="items">{tasks.data.items.map((t) => <li key={t.id}><div><Link to={'/tareas?abrir=' + t.id}>{t.title}</Link><small>{[t.dueOn && 'Para el ' + date(t.dueOn), t.caseReference].filter(Boolean).join(', ')}</small></div></li>)}</ul></Panel>}
              {budgets.data && budgets.data.items.length > 0 && <Panel title="Presupuestos" actions={<Link to={'/facturacion/presupuestos?clientId=' + id}>Ver todos</Link>}><ul className="items">{budgets.data.items.map((b) => <li key={b.id}><div><Link to={'/facturacion/presupuestos/' + b.id}>{b.title}</Link><small>{b.number}, {money(b.total)}</small></div><Badge code={b.status}>{BUDGET[b.status]}</Badge></li>)}</ul></Panel>}
              {retainers.data && retainers.data.length > 0 && <Panel title="Provisiones de fondos"><ul className="items">{retainers.data.map((r) => <li key={r.id}><div>{r.concept}<small>{r.caseReference}</small></div><span><strong>{money(r.balance)}</strong> disponibles</span></li>)}</ul></Panel>}
              {can('communications.use') && <Panel title="Comunicaciones"><p><Link to={'/comunicaciones?clientId=' + id}>Ver sus conversaciones</Link></p></Panel>}
              <Panel title="Contactos" actions={can('clients.write') && <Button small onClick={() => setOpen('contact')}>Añadir</Button>}><Load q={contacts} rows={2}>{(p) => p.items.length === 0 ? <p className="muted">Sin contactos.</p> : <ul className="items">{p.items.map((x) => <li key={x.id}><div>{x.name}<small>{CONTACT_KIND[x.kind]}{x.phone ? `, ${x.phone}` : ''}</small></div></li>)}</ul>}</Load></Panel>
              {docs.data && docs.data.items.length > 0 && <Panel title="Últimos documentos" actions={<Link to={'/documentos?clientId=' + id}>Ver todos</Link>}><ul className="items">{docs.data.items.map((d) => <li key={d.id}><div><Link to={'/documentos?abrir=' + d.id}>{d.name}</Link><small>{date(d.createdAt)}{d.caseReference ? `, ${d.caseReference}` : ''}</small></div></li>)}</ul></Panel>}
            </div>
          </div>
          {open === 'edit' && <EditClient client={c} onClose={close} />}
          {open === 'case' && <NewCase clientId={id} clientLabel={name} onClose={close} />}
          {open === 'doc' && <NewDocument clientId={id} clientLabel={name} onClose={close} />}
          {open === 'contact' && <ContactForm initial={{ clientId: id, clientName: name }} onClose={close} />}
          {open === 'portal' && <InvitePortal clientId={id!} name={name} email={c.email} onClose={close} />}
          {open === 'delete' && <Confirm title="Enviar cliente a la papelera" action="Enviar a la papelera" danger onClose={close} onConfirm={async () => { await run(async () => { await del('/api/clients/' + id); go('/clientes') }, 'Cliente en la papelera') }}><p>Podrá recuperarse desde Administración. No es posible si tiene expedientes abiertos.</p></Confirm>}
        </>
      )
    }}</Load>
  )
}

function InvitePortal({ clientId, name, email, onClose }: { clientId: string; name: string; email: string | null; onClose: () => void }) {
  const role = useApi<{ portalRoleId: string }>('/api/portal-role')
  return <Load q={role}>{(r) => <FormModal title="Dar acceso al portal" size="sm" intro={<p className="muted">Verá solo los expedientes marcados como visibles y lo que se comparta con él.</p>} initial={{ fullName: name, email }} fields={[{ name: 'fullName', label: 'Nombre', required: true }, { name: 'email', label: 'Correo', type: 'email', required: true }]} submit="Enviar invitación" done={(x: Values) => (x.link ? 'Invitación creada. El correo está en modo demostración' : 'Invitación enviada')} onClose={onClose}
    onSubmit={(v) => post('/api/users/invite', { ...v, roleId: r.portalRoleId, clientId })} />}</Load>
}

type Contact = { id: string; clientId: string | null; clientName: string | null; kind: string; name: string; taxId: string | null; email: string | null; phone: string | null; company: string | null; position: string | null }
function ContactForm({ initial, onClose }: { initial: Values; onClose: () => void }) {
  const fields: Field[] = [{ name: 'name', label: 'Nombre', required: true }, { name: 'kind', label: 'Tipo', type: 'select', options: options(CONTACT_KIND), required: true, half: true }, { name: 'taxId', label: 'NIF', half: true }, { name: 'clientId', label: 'Cliente', type: 'client', initialLabel: initial.clientName }, { name: 'email', label: 'Correo', type: 'email', half: true }, { name: 'phone', label: 'Teléfono', type: 'tel', half: true }, { name: 'company', label: 'Empresa', half: true }, { name: 'position', label: 'Cargo', half: true }, { name: 'notes', label: 'Notas', type: 'textarea', rows: 3 }]
  return <FormModal title={initial.id ? 'Editar contacto' : 'Nuevo contacto'} fields={fields} initial={{ kind: 'CONTACTO', ...initial }} submit="Guardar contacto" done="Contacto guardado" onClose={onClose} onSubmit={(v) => (initial.id ? put('/api/contacts/' + initial.id, v) : post('/api/contacts', v))} />
}

export function Contacts() {
  const { query } = useFilters()
  const q = useApi<Page<Contact>>('/api/contacts' + query(), { keep: true })
  const can = useCan()
  const { run } = useAct()
  const [edit, setEdit] = useState<Values | null>(null)
  const [remove, setRemove] = useState<Contact | null>(null)
  const add = can('clients.write') && <Button kind="primary" onClick={() => setEdit({})}><Plus size={17} aria-hidden />Nuevo contacto</Button>
  return (
    <>
      <PageHead title="Contactos">{add}</PageHead>
      <ClientTabs />
      <Filters><SearchBox placeholder="Nombre, empresa o correo" /><FilterSelect name="kind" label="Tipo" options={options(CONTACT_KIND)} /></Filters>
      <Panel flush><List q={q} caption="Contactos" empty={<Empty title="Sin contactos" action={add}>Guarde aquí representantes, profesionales y empresas vinculadas.</Empty>} columns={[
        { key: 'name', label: 'Nombre', wide: true, render: (c) => <>{can('clients.write') ? <button className="link" onClick={() => setEdit(c)}>{c.name}</button> : c.name}<small>{[c.position, c.company].filter(Boolean).join(', ')}</small></> }, { key: 'kind', label: 'Tipo', hide: 'sm', render: (c) => CONTACT_KIND[c.kind] }, { key: 'clientName', label: 'Cliente', render: (c) => c.clientId && <Link to={'/clientes/' + c.clientId}>{c.clientName}</Link> }, { key: 'phone', label: 'Teléfono', hide: 'sm' }, { key: 'email', label: 'Correo', hide: 'md' },
        { key: 'x', label: '', render: (c) => can('clients.write') && <Menu label={'Acciones de ' + c.name} items={[{ text: 'Editar', run: () => setEdit(c) }, { text: 'Enviar a la papelera', danger: true, run: () => setRemove(c) }]} /> },
      ]} /></Panel>
      {edit && <ContactForm initial={edit} onClose={() => setEdit(null)} />}
      {remove && <Confirm title="Enviar contacto a la papelera" action="Enviar a la papelera" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/contacts/' + remove.id), 'Contacto en la papelera')}><p>{remove.name}</p></Confirm>}
    </>
  )
}

type Lead = { id: string; name: string; phone: string | null; email: string | null; area: string | null; matter: string | null; status: string; estimatedValue: number | null; nextAction: string | null; followUpOn: string | null; responsibleName: string | null; clientId: string | null }
const LEAD_OPTIONS = options(LEAD).filter(([k]) => k !== 'CONVERTIDO')
const leadFields: Field[] = [{ name: 'name', label: 'Nombre', required: true }, { name: 'email', label: 'Correo', type: 'email', half: true }, { name: 'phone', label: 'Teléfono', type: 'tel', half: true }, { name: 'taxId', label: 'NIF', half: true }, { name: 'source', label: 'Origen', half: true }, { name: 'area', label: 'Área', half: true }, { name: 'estimatedValue', label: 'Valor estimado (€)', type: 'number', min: 0, step: '0.01', half: true }, { name: 'matter', label: 'Asunto que plantea' }, { name: 'status', label: 'Estado', type: 'select', options: LEAD_OPTIONS, required: true, half: true }, { name: 'responsibleId', label: 'Responsable', type: 'staff', half: true }, { name: 'nextAction', label: 'Siguiente paso', half: true }, { name: 'followUpOn', label: 'Volver a contactar el', type: 'date', half: true }, { name: 'notes', label: 'Notas', type: 'textarea', rows: 3 }]

export function Leads() {
  const { values, set, query } = useFilters()
  const q = useApi<Page<Lead>>('/api/leads' + query({ abrir: '', size: 50 }), { keep: true })
  const { run } = useAct()
  const can = useCan()
  const [edit, setEdit] = useState<Values | null>(null)
  const [convert, setConvert] = useState<Values | null>(null)
  const [remove, setRemove] = useState<Lead | null>(null)
  const open = q.data?.items.find((l) => l.id === values.abrir)
  const add = <Button kind="primary" onClick={() => setEdit({ status: 'NUEVO' })}><Plus size={17} aria-hidden />Nuevo potencial</Button>
  const toClient = (l: Values) => setConvert({ lead: l.id, firstName: l.name, legalName: l.name, taxId: l.taxId, email: l.email, phone: l.phone, source: l.source, notes: l.notes })
  return (
    <>
      <PageHead title="Potenciales clientes">{add}</PageHead>
      <ClientTabs />
      <Filters><SearchBox placeholder="Nombre o asunto" /><FilterSelect name="status" label="Estado" options={options(LEAD)} /></Filters>
      <Panel flush><List q={q} caption="Potenciales clientes" empty={<Empty title="Sin potenciales clientes" action={add}>Registre aquí las consultas para no perder su seguimiento.</Empty>} columns={[
        { key: 'name', label: 'Nombre', wide: true, render: (l) => <><button className="link" onClick={() => set({ abrir: l.id, page: values.page })}>{l.name}</button><small>{[l.area, l.matter].filter(Boolean).join(': ')}</small></> }, { key: 'status', label: 'Estado', render: (l) => <Badge code={l.status}>{LEAD[l.status]}</Badge> }, { key: 'followUpOn', label: 'Siguiente contacto', render: (l) => l.clientId ? '' : <><Due day={l.followUpOn} /><small>{l.nextAction}</small></> },
        { key: 'estimatedValue', label: 'Valor estimado', num: true, hide: 'sm', render: (l) => l.estimatedValue ? money(l.estimatedValue) : '' }, { key: 'responsibleName', label: 'Responsable', hide: 'md' },
        { key: 'x', label: '', render: (l) => !l.clientId && <Menu label={'Acciones de ' + l.name} items={[can('clients.write') && { text: 'Convertir en cliente', run: () => toClient(l) }, { text: 'Editar', run: () => setEdit(l) }, { text: 'Enviar a la papelera', danger: true, run: () => setRemove(l) }]} /> },
      ]} /></Panel>
      {open && <LeadDialog lead={open} onClose={() => set({ abrir: null, page: values.page })} />}
      {edit && <FormModal title={edit.id ? 'Editar potencial cliente' : 'Nuevo potencial cliente'} fields={leadFields} initial={edit} submit="Guardar" done="Guardado" onClose={() => setEdit(null)} onSubmit={(v) => (edit.id ? put('/api/leads/' + edit.id, v) : post('/api/leads', v))} />}
      {convert && <NewClient lead={convert.lead} initial={{ ...convert, lead: undefined }} onClose={() => setConvert(null)} />}
      {remove && <Confirm title="Enviar a la papelera" action="Enviar a la papelera" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/leads/' + remove.id), 'En la papelera')}><p>{remove.name}</p></Confirm>}
    </>
  )
}

function LeadDialog({ lead, onClose }: { lead: Lead; onClose: () => void }) {
  const q = useApi<{ note: string; createdAt: string; author: string | null }[]>(`/api/leads/${lead.id}/events`)
  const { run } = useAct()
  return (
    <Dialog title={lead.name} onClose={onClose}>
      <Facts items={[['Estado', LEAD[lead.status]], ['Asunto', lead.matter], ['Teléfono', lead.phone], ['Correo', lead.email], ['Siguiente paso', lead.nextAction], ['Cliente', lead.clientId && <Link to={'/clientes/' + lead.clientId}>Abrir ficha</Link>]]} />
      <h3>Seguimiento</h3>
      <Form fields={[{ name: 'note', label: 'Anotar un contacto', type: 'textarea', rows: 2, required: true }]} submit="Añadir" onSubmit={(v) => run(() => post(`/api/leads/${lead.id}/events`, v), 'Anotado')} />
      <Load q={q} rows={2}>{(l) => l.length === 0 ? <p className="muted">Sin anotaciones.</p> : <ul className="items">{l.map((e, i) => <li key={i}><div>{e.note}<small>{e.author}, {dateTime(e.createdAt)}</small></div></li>)}</ul>}</Load>
    </Dialog>
  )
}

export function Conflicts() {
  const { values } = useFilters()
  const q = useApi<Omit<ConflictCheck, 'matches'>[]>('/api/conflicts' + (values.status ? '?status=' + values.status : ''))
  const [open, setOpen] = useState('')
  const [check, setCheck] = useState(false)
  const [page, setPage] = useState(0)
  return (
    <>
      <PageHead title="Conflictos de intereses" note="Cada alta de cliente y expediente se compara con clientes, contrarios y contactos anteriores."><Button kind="primary" onClick={() => setCheck(true)}>Comprobar un nombre</Button></PageHead>
      <ClientTabs />
      <Filters><FilterSelect name="status" label="Resultado" options={options(CONFLICT)} /></Filters>
      <Panel flush><Load q={q}>{(l) => l.length === 0 ? <Empty title="Sin comprobaciones" /> : <><Table rows={l.slice(page * 25, page * 25 + 25)} caption="Comprobaciones" columns={[{ key: 'subject', label: 'Comprobación', wide: true, render: (c) => <button className="link" onClick={() => setOpen(c.id)}>{c.subject}</button> }, { key: 'status', label: 'Resultado', render: (c) => <Badge code={c.status}>{CONFLICT[c.status]}</Badge> }, { key: 'createdByName', label: 'Comprobó', hide: 'sm' }, { key: 'createdAt', label: 'Fecha', render: (c) => dateTime(c.createdAt) }, { key: 'decidedByName', label: 'Decidió', hide: 'md' }]} /><Pager page={{ items: [], total: l.length, page, size: 25 }} onPage={setPage} /></>}</Load></Panel>
      {open && <ConflictReview id={open} onClose={() => setOpen('')} />}
      {check && <FormModal title="Comprobar conflicto" size="sm" initial={{ role: 'CLIENTE' }} fields={[{ name: 'name', label: 'Nombre o razón social', required: true }, { name: 'taxId', label: 'NIF' }, { name: 'role', label: 'Sería', type: 'select', required: true, options: [['CLIENTE', 'Cliente'], ['CONTRARIO', 'Parte contraria']] }]} submit="Comprobar" onClose={() => setCheck(false)} onSubmit={async (v) => { const c = await post<ConflictCheck>('/api/conflicts', { context: 'CONSULTA', subject: 'Consulta: ' + v.name, terms: [{ role: v.role, name: v.name, taxId: v.taxId }] }); setOpen(c.id) }} />}
    </>
  )
}

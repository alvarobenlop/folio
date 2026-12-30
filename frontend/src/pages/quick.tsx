import { useState, type ReactNode } from 'react'
import { useNavigate } from 'react-router'
import { ApiError, post, put, upload } from '../lib/api'
import { addDays, dateTime, fromLocalInput, isoDay, toLocalInput } from '../lib/format'
import { useApi, useCatalogs, useRefresh } from '../lib/hooks'
import { ACTIVITY, APPOINTMENT, APPOINTMENT_STATUS, CLIENT_KIND, CLIENT_STATUS, COMM, CONFLICT, DOC, FEE, options, PRIORITY, VISIBILITY } from '../lib/labels'
import { useCan, useSession } from '../lib/session'
import { Badge, Button, Dialog, Load, Notice, Table } from '../ui'
import { Form, FormModal, type Field, type Values } from '../ui/form'
import { toast } from '../ui/toast'

type Close = { onClose: () => void }

export type ConflictCheck = { id: string; context: string; subject: string; terms: string[]; status: string; decisionNotes: string | null; decidedByName: string | null; decidedAt: string | null; createdByName: string; createdAt: string; matches: { id: string; term: string; sourceType: string; matchedName: string; matchedTaxId: string | null; relation: string; exact: boolean; score: number }[] }

/** Revisión de un posible conflicto. La decisión y su motivo quedan registrados. */
export function ConflictReview({ id, onAuthorized, onClose }: { id: string; onAuthorized?: () => void; onClose: () => void }) {
  const q = useApi<ConflictCheck>('/api/conflicts/' + id)
  const can = useCan()
  const refresh = useRefresh()
  const [choice, setChoice] = useState<boolean | null>(null)
  return (
    <Dialog title="Revisión de conflicto de intereses" onClose={onClose} size="lg">
      <Load q={q}>{(c) => (
        <div className="stack wide">
          <div className="row between"><p><strong>{c.subject}</strong><br /><span className="muted">Comprobado por {c.createdByName} el {dateTime(c.createdAt)}. Términos: {c.terms.map((t) => t.replace(/^\w+:/, '')).join('; ')}</span></p><Badge code={c.status}>{CONFLICT[c.status]}</Badge></div>
          {c.matches.length > 0 && <Table caption="Coincidencias encontradas" rows={c.matches} columns={[
            { key: 'matchedName', label: 'Coincide con', wide: true, render: (m) => <>{m.matchedName}{m.matchedTaxId && <small>{m.matchedTaxId}</small>}</> },
            { key: 'relation', label: 'Relación con el despacho', wide: true }, { key: 'term', label: 'Se buscó' },
            { key: 'exact', label: 'Coincidencia', render: (m) => <Badge tone={m.exact ? 'red' : 'amber'}>{m.exact ? 'Exacta' : `Parecida, ${Math.round(m.score * 100)} %`}</Badge> },
          ]} />}
          {c.status === 'PENDIENTE' && (can('conflicts.decide')
            ? choice === null
              ? <div className="stack"><p>Compruebe las coincidencias y decida. Folio no resuelve el conflicto por usted.</p><div className="row"><Button kind="primary" onClick={() => setChoice(true)}>No hay conflicto, continuar</Button><Button kind="danger" onClick={() => setChoice(false)}>Hay conflicto, rechazar</Button></div></div>
              : <Form fields={[{ name: 'notes', label: choice ? 'Por qué puede aceptarse' : 'Motivo del rechazo', type: 'textarea', required: true, hint: 'Se guarda con su nombre y la fecha.' }]} submit={choice ? 'Autorizar' : 'Rechazar'} onCancel={() => setChoice(null)}
                onSubmit={async (v) => { await post(`/api/conflicts/${id}/decision`, { authorize: choice, notes: v.notes }); toast(choice ? 'Conflicto revisado y autorizado' : 'Rechazo registrado'); await refresh(); if (choice && onAuthorized) onAuthorized(); else onClose() }} />
            : <Notice tone="amber">Una persona con permiso para resolver conflictos debe revisarlo. Ya consta como pendiente.</Notice>)}
          {c.decidedAt && <Notice tone={c.status === 'AUTORIZADO' ? 'green' : 'red'}>{CONFLICT[c.status]} por {c.decidedByName} el {dateTime(c.decidedAt)}. {c.decisionNotes}</Notice>}
        </div>
      )}</Load>
    </Dialog>
  )
}

/** Alta con control de conflictos: si hay coincidencias, se revisan sin perder lo escrito. */
function Gated({ title, fields, initial, submit, onClose, onSubmit, size, children }: Close & { title: string; fields: Field[]; initial: Values; submit: string; size?: 'lg'; onSubmit: (v: Values) => Promise<unknown>; children?: (v: Values, set: (o: Values) => void) => ReactNode }) {
  const [check, setCheck] = useState<{ id: string; v: Values } | null>(null)
  const [passed, setPassed] = useState<string | null>(null)
  const refresh = useRefresh()
  const send = async (v: Values, id: string | null) => {
    try {
      await onSubmit({ ...v, conflictCheckId: id })
      refresh()
    } catch (e) {
      const x = e as ApiError
      if (x.code === 'CONFLICTO_DESACTUALIZADO') { setPassed(null); return send(v, null) }
      if (x.code === 'CONFLICTO_INTERESES') { setCheck({ id: x.fields.checkId, v }); return }
      throw e
    }
  }
  return (
    <>
      <Dialog title={title} onClose={onClose} size={size}><Form fields={fields} initial={initial} submit={submit} onCancel={onClose} onSubmit={(v) => send(v, passed)}>{children}</Form></Dialog>
      {check && <ConflictReview id={check.id} onClose={() => setCheck(null)} onAuthorized={() => { const c = check; setPassed(c.id); setCheck(null); send(c.v, c.id).catch((e) => toast(e.message, 'error')) }} />}
    </>
  )
}

export const clientFields = (): Field[] => {
  const org = (v: Values) => v.kind === 'PERSONA_JURIDICA'
  return [
    { name: 'kind', label: 'Tipo de cliente', type: 'select', options: options(CLIENT_KIND), required: true, half: true },
    { name: 'taxId', label: 'NIF, NIE o CIF', half: true, max: 20 },
    { name: 'legalName', label: 'Razón social', required: true, show: org, max: 200 },
    { name: 'firstName', label: 'Nombre', required: true, half: true, show: (v) => !org(v), max: 100 },
    { name: 'lastName', label: 'Apellidos', half: true, show: (v) => !org(v), max: 150 },
    { name: 'email', label: 'Correo', type: 'email', half: true }, { name: 'phone', label: 'Teléfono', type: 'tel', half: true },
    { name: 'address', label: 'Dirección' }, { name: 'postalCode', label: 'Código postal', half: true, max: 10 }, { name: 'city', label: 'Ciudad', half: true },
    { name: 'province', label: 'Provincia', half: true }, { name: 'source', label: 'Cómo llegó al despacho', half: true, placeholder: 'Recomendación, web…' },
    { name: 'responsibleId', label: 'Responsable', type: 'staff', half: true }, { name: 'commPreference', label: 'Prefiere que le contacten por', type: 'select', options: options(COMM), half: true },
    { name: 'birthDate', label: 'Fecha de nacimiento', type: 'date', half: true, show: (v) => !org(v) }, { name: 'privacyInformedAt', label: 'Informado sobre protección de datos el', type: 'date', half: true },
    { name: 'notes', label: 'Notas internas', type: 'textarea', rows: 3 },
  ]
}

export function NewClient({ onClose, initial, lead }: Close & { initial?: Values; lead?: string }) {
  const go = useNavigate()
  const s = useSession()
  return <Gated title={lead ? 'Convertir en cliente' : 'Nuevo cliente'} fields={clientFields()} initial={{ kind: 'PERSONA_FISICA', responsibleId: s.user.id, country: 'España', since: isoDay(), ...initial }} submit="Crear cliente" onClose={onClose}
    onSubmit={async (v) => { const c = await post<{ id: string }>(lead ? `/api/leads/${lead}/convert` : '/api/clients', v); toast('Cliente creado'); onClose(); go('/clientes/' + c.id) }} />
}

export function EditClient({ client, onClose }: Close & { client: Values }) {
  return <FormModal title="Editar cliente" fields={[...clientFields(), { name: 'status', label: 'Estado', type: 'select', options: options(CLIENT_STATUS), required: true, half: true }, { name: 'marketingConsent', label: 'Acepta recibir comunicaciones comerciales', type: 'checkbox' }]} initial={client} submit="Guardar cambios" done="Cliente actualizado" onClose={onClose} onSubmit={(v) => put('/api/clients/' + client.id, v)} />
}

export function useCaseFields(edit?: { clientLabel: string }): Field[] {
  const c = useCatalogs()
  return [
    { name: 'title', label: 'Asunto', required: true, max: 250 },
    { name: 'clientId', label: 'Cliente', type: 'client', required: true, initialLabel: edit?.clientLabel },
    { name: 'areaId', label: 'Área', type: 'select', required: true, half: true, options: c?.areas.filter((a) => a.active).map((a) => [a.id, a.name]) ?? [] },
    { name: 'responsibleId', label: 'Abogado responsable', type: 'staff', required: true, half: true },
    { name: 'collaboratorIds', label: 'Equipo con acceso', type: 'team' },
    { name: 'procedureType', label: 'Procedimiento', half: true }, { name: 'openedOn', label: 'Fecha de apertura', type: 'date', half: true },
    { name: 'court', label: 'Órgano judicial', half: true }, { name: 'courtNumber', label: 'Número de autos', half: true, placeholder: '123/2026' },
    { name: 'judicialDistrict', label: 'Partido judicial', half: true }, { name: 'nig', label: 'NIG', half: true, max: 25 },
    { name: 'feeType', label: 'Honorarios', type: 'select', options: options(FEE), half: true }, { name: 'agreedFee', label: 'Importe acordado (€)', type: 'number', min: 0, step: '0.01', half: true, show: (v) => ['FIJO', 'IGUALA'].includes(v.feeType) },
    { name: 'description', label: 'Descripción', type: 'textarea', rows: 3 },
    { name: 'portalVisible', label: 'El cliente ve este expediente en su portal', type: 'checkbox' },
  ]
}

export function NewCase({ onClose, clientId, clientLabel }: Close & { clientId?: string; clientLabel?: string }) {
  const go = useNavigate()
  const s = useSession()
  const fields = useCaseFields(clientLabel ? { clientLabel } : undefined)
  return (
    <Gated title="Abrir expediente" size="lg" initial={{ clientId, responsibleId: s.user.id, openedOn: isoDay(), collaboratorIds: [], opponents: [{ name: '', taxId: '' }] }} fields={fields} submit="Abrir expediente" onClose={onClose}
      onSubmit={async ({ opponents, ...v }) => {
        const parties = opponents.filter((o: Values) => o.name.trim()).map((o: Values) => ({ kind: 'CONTRARIO', name: o.name.trim(), taxId: o.taxId || null }))
        const c = await post<{ id: string; reference: string }>('/api/cases', { ...v, parties })
        toast(`Expediente ${c.reference} abierto`)
        onClose()
        go('/expedientes/' + c.id)
      }}>
      {(v, set) => (
        <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0 }}>
          <legend className="lbl" style={{ marginBottom: 8 }}>Partes contrarias</legend>
          <small className="muted">Se comprueban contra clientes y asuntos anteriores antes de abrir.</small>
          {v.opponents.map((o: Values, i: number) => {
            const change = (x: Values) => set({ opponents: v.opponents.map((y: Values, j: number) => (j === i ? { ...y, ...x } : y)) })
            return <div key={i} className="grid"><input aria-label={`Nombre de la parte contraria ${i + 1}`} placeholder="Nombre o razón social" value={o.name} onChange={(e) => change({ name: e.target.value })} /><input aria-label={`NIF de la parte contraria ${i + 1}`} placeholder="NIF (opcional)" value={o.taxId} onChange={(e) => change({ taxId: e.target.value })} /></div>
          })}
          <div><Button small onClick={() => set({ opponents: [...v.opponents, { name: '', taxId: '' }] })}>Añadir otra</Button></div>
        </fieldset>
      )}
    </Gated>
  )
}

const caseField = (label?: string, required = false): Field => ({ name: 'caseId', label: 'Expediente', type: 'case', required, initialLabel: label })
type InCase = Close & { caseId?: string; caseLabel?: string }

export function NewTask({ onClose, caseId, caseLabel, task, preset }: InCase & { task?: Values; preset?: string }) {
  const s = useSession()
  return <FormModal title={task ? 'Editar tarea' : 'Nueva tarea'} initial={task ?? { caseId, title: preset, assigneeId: s.user.id, priority: 'MEDIA', collaboratorIds: [], documentIds: [] }} submit={task ? 'Guardar cambios' : 'Crear tarea'} done={task ? 'Tarea actualizada' : 'Tarea creada'} onClose={onClose}
    fields={[{ name: 'title', label: 'Qué hay que hacer', required: true, max: 250 }, caseField(caseLabel ?? (task?.caseReference ? `${task.caseReference} ${task.caseTitle}` : undefined)), { name: 'assigneeId', label: 'Asignada a', type: 'staff', half: true }, { name: 'dueOn', label: 'Vence el', type: 'date', half: true }, { name: 'priority', label: 'Prioridad', type: 'select', required: true, options: options(PRIORITY) }, { name: 'collaboratorIds', label: 'Colaboran', type: 'team' }, { name: 'description', label: 'Detalles', type: 'textarea' }, { name: 'documentIds', label: 'Documentos del expediente', type: 'documents' }]}
    onSubmit={(v) => (task ? put('/api/tasks/' + task.id, v) : post('/api/tasks', v))} />
}

export function NewAppointment({ onClose, caseId, caseLabel, day, appointment }: InCase & { day?: string; appointment?: Values }) {
  const s = useSession()
  const start = `${day ?? addDays(isoDay(), 1)}T10:00`
  return <FormModal title={appointment ? 'Editar cita' : 'Nueva cita'} submit={appointment ? 'Guardar cambios' : 'Añadir a la agenda'} done="Agenda actualizada" onClose={onClose}
    initial={appointment ? { ...appointment, startsAt: toLocalInput(appointment.startsAt), endsAt: toLocalInput(appointment.endsAt) } : { caseId, type: 'REUNION', userId: s.user.id, startsAt: start, endsAt: start.replace('10:00', '11:00') }}
    fields={[{ name: 'title', label: 'Título', required: true, max: 250 }, { name: 'type', label: 'Tipo', type: 'select', options: options(APPOINTMENT), required: true, half: true }, { name: 'userId', label: 'Agenda de', type: 'staff', required: true, half: true }, { name: 'startsAt', label: 'Empieza', type: 'datetime-local', required: true, half: true }, { name: 'endsAt', label: 'Termina', type: 'datetime-local', required: true, half: true }, { name: 'location', label: 'Lugar' }, caseField(caseLabel ?? appointment?.caseReference), { name: 'clientId', label: 'Cliente', type: 'client', show: (v) => !v.caseId, initialLabel: appointment?.clientName }, { name: 'visibleToClient', label: 'El cliente la ve en su portal', type: 'checkbox', show: (v) => !!(v.caseId || v.clientId) }, ...(appointment ? [{ name: 'status', label: 'Estado', type: 'select', options: options(APPOINTMENT_STATUS), required: true } as Field] : []), { name: 'notes', label: 'Notas', type: 'textarea', rows: 3 }]}
    onSubmit={(v) => { const b = { ...v, startsAt: fromLocalInput(v.startsAt), endsAt: fromLocalInput(v.endsAt) }; return appointment ? put('/api/appointments/' + appointment.id, b) : post('/api/appointments', b) }} />
}

export const docFields = (can: (p: string) => boolean): Field[] => [
  { name: 'category', label: 'Tipo de documento', type: 'select', options: options(DOC), required: true, half: true },
  { name: 'visibility', label: 'Quién lo ve', type: 'select', required: true, half: true, options: options(VISIBILITY).filter(([k]) => k !== 'COMPARTIDO' || can('documents.share')) },
  { name: 'allowedUserIds', label: 'Personas con acceso', type: 'team', show: (v) => v.visibility === 'RESTRINGIDO' }, { name: 'tags', label: 'Etiquetas', type: 'tags' },
]

export function NewDocument({ onClose, caseId, caseLabel, clientId, clientLabel }: InCase & { clientId?: string; clientLabel?: string }) {
  const s = useSession()
  const can = useCan()
  const go = useNavigate()
  return <FormModal title="Subir documentos" initial={{ caseId, clientId, category: 'OTRO', visibility: 'INTERNO' }} submit="Subir" onClose={onClose}
    fields={[{ name: 'files', label: 'Archivos', type: 'files', required: true, accept: '.pdf,.docx,.xlsx,.csv,.txt,.jpg,.jpeg,.png', hint: `PDF, DOCX, XLSX, CSV, TXT, JPG o PNG, hasta ${s.organization.documentMaxMb} MB cada uno.` }, caseField(caseLabel), { name: 'clientId', label: 'Cliente', type: 'client', show: (v) => !v.caseId, initialLabel: clientLabel }, ...docFields(can)]}
    onSubmit={async ({ files, ...m }) => {
      const failed: string[] = []
      let last = ''
      for (const f of files as File[]) {
        try { last = (await upload<{ id: string }>('/api/documents', { file: f, meta: { name: f.name.replace(/\.[^.]+$/, ''), category: m.category, tags: m.tags, visibility: m.visibility, caseId: m.caseId, clientId: m.caseId ? null : m.clientId, allowedUserIds: m.allowedUserIds ?? null } })).id } catch (e) { failed.push(`${f.name}: ${(e as Error).message}`) }
      }
      if (failed.length) throw new Error(failed.join('. '))
      toast(files.length === 1 ? 'Documento subido' : `${files.length} documentos subidos`)
      if (files.length === 1 && !caseId && !clientId) go('/documentos?abrir=' + last)
    }} />
}

export function NewActivity({ onClose, caseId, activity }: Close & { caseId: string; activity?: Values }) {
  const can = useCan()
  return <FormModal title={activity ? 'Editar actuación' : 'Registrar actuación'} initial={activity ? { ...activity, occurredAt: toLocalInput(activity.occurredAt) } : { caseId, type: 'GESTION', occurredAt: toLocalInput(new Date().toISOString()), documentIds: [] }} submit={activity ? 'Guardar cambios' : 'Registrar'} done={activity ? 'Actuación actualizada' : 'Actuación registrada'} onClose={onClose}
    fields={[{ name: 'type', label: 'Tipo', type: 'select', options: options(ACTIVITY), required: true, half: true }, { name: 'occurredAt', label: 'Fecha y hora', type: 'datetime-local', required: true, half: true }, { name: 'title', label: 'Título', required: true, max: 250 }, { name: 'description', label: 'Detalle', type: 'textarea' }, { name: 'client', label: 'Mostrar al cliente en su portal', type: 'checkbox', show: () => can('documents.share'), hint: 'Solo lo que redacte aquí será visible. El resto de la bitácora sigue siendo interna.' }, { name: 'documentIds', label: 'Documentos relacionados', type: 'documents' }]}
    onSubmit={({ client, ...v }) => { const b = { ...v, visibility: client ? 'CLIENTE' : 'INTERNA', occurredAt: fromLocalInput(v.occurredAt) }; return activity ? put('/api/activities/' + activity.id, b) : post(`/api/cases/${caseId}/activities`, b) }} />
}

const TIME_TYPES = ['Estudio', 'Redacción', 'Reunión', 'Llamada', 'Vista', 'Negociación', 'Desplazamiento', 'Otro']
export function NewTime({ onClose, caseId, caseLabel, entry }: InCase & { entry?: Values }) {
  return <FormModal title={entry ? 'Editar horas' : 'Registrar horas'} initial={entry ? { ...entry, h: Math.floor(entry.minutes / 60), m: entry.minutes % 60 } : { caseId, workedOn: isoDay(), activityType: 'Estudio', h: 0, m: 30, billable: true }} submit={entry ? 'Guardar cambios' : 'Registrar'} done="Horas registradas" onClose={onClose}
    fields={[caseField(caseLabel ?? (entry ? entry.caseReference : undefined), true), { name: 'workedOn', label: 'Día', type: 'date', required: true, half: true, max: isoDay() }, { name: 'activityType', label: 'Actividad', type: 'select', required: true, half: true, options: TIME_TYPES.map((t) => [t, t]) }, { name: 'h', label: 'Horas', type: 'number', min: 0, max: 24, required: true, half: true }, { name: 'm', label: 'Minutos', type: 'number', min: 0, max: 59, required: true, half: true }, { name: 'description', label: 'Descripción', hint: 'Aparecerá en la factura si las horas se cobran.' }, { name: 'billable', label: 'Se factura al cliente', type: 'checkbox' }]}
    onSubmit={({ h, m, ...v }) => { const b = { ...v, minutes: h * 60 + m, rate: entry?.rate ?? null }; return entry ? put('/api/time-entries/' + entry.id, b) : post('/api/time-entries', b) }} />
}

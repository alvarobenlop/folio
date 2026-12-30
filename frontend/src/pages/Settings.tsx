import { useState } from 'react'
import { api, del, post, put } from '../lib/api'
import { date, dateTime, number } from '../lib/format'
import { useAct, useApi, useCatalogs } from '../lib/hooks'
import { CATEGORY, options, PROVIDER } from '../lib/labels'
import { useAuth, useSession } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Dot, Load, Notice, PageHead, Panel, Table } from '../ui'
import { Form, FormModal, type Values } from '../ui/form'
import { toast } from '../ui/toast'
import { AccessTable, browser, type Access } from './Admin'
import { SettingsTabs } from './SettingsTabs'

export function Firm() {
  const q = useApi<Values>('/api/settings')
  const regions = useCatalogs()?.regions ?? []
  const { refresh } = useAuth()
  return (
    <>
      <PageHead title="Despacho" />
      <SettingsTabs />
      <Panel><Load q={q}>{(o) => <Form initial={{ ...o, reminders: o.reminderDays.join(', ') }} submit="Guardar cambios" fields={[
        { name: 'name', label: 'Nombre comercial', required: true, half: true }, { name: 'legalName', label: 'Razón social', half: true, hint: 'Aparece como emisor en las facturas.' }, { name: 'taxId', label: 'NIF', half: true }, { name: 'iban', label: 'IBAN para cobros', half: true },
        { name: 'address', label: 'Dirección' }, { name: 'postalCode', label: 'Código postal', half: true }, { name: 'city', label: 'Ciudad', half: true }, { name: 'province', label: 'Provincia', half: true }, { name: 'regionCode', label: 'Comunidad autónoma', type: 'select', required: true, options: regions.map((r) => [r.code, r.name]), half: true, hint: 'Decide qué festivos se usan por defecto.' },
        { name: 'phone', label: 'Teléfono', type: 'tel', half: true }, { name: 'email', label: 'Correo', type: 'email', half: true }, { name: 'caseRefPattern', label: 'Formato de la referencia', required: true, half: true, hint: '{YYYY} es el año y {NNN} el número.' }, { name: 'reminders', label: 'Avisar de los plazos (días antes)', required: true, half: true, hint: 'Separados por comas. 0 es el mismo día.' },
        { name: 'defaultIrpf', label: 'IRPF habitual (%)', type: 'number', min: 0, max: 50, step: '0.01', required: true, half: true }, { name: 'invoiceDueDays', label: 'Vencimiento de facturas (días)', type: 'number', min: 0, max: 365, required: true, half: true }, { name: 'documentMaxMb', label: 'Tamaño máximo por documento (MB)', type: 'number', min: 1, max: 200, required: true, half: true }, { name: 'retentionYears', label: 'Conservación mínima (años)', type: 'number', min: 1, max: 30, required: true, half: true, hint: 'Un expediente cerrado no puede borrarse definitivamente antes.' },
      ]} onSubmit={async (v) => { const reminderDays = String(v.reminders).split(',').map((x) => Number(x.trim())); if (reminderDays.some((n) => !Number.isInteger(n))) throw Object.assign(new Error(), { fields: { reminders: 'Escriba números separados por comas' } }); await put('/api/settings', { ...v, reminderDays }); toast('Configuración guardada'); await refresh() }} />}</Load></Panel>
    </>
  )
}

export function CatalogsPage() {
  const c = useCatalogs()
  const [area, setArea] = useState<Values | null>(null)
  const [status, setStatus] = useState<Values | null>(null)
  const state = (x: { active: boolean }) => <Badge tone={x.active ? 'green' : 'neutral'}>{x.active ? 'En uso' : 'Retirado'}</Badge>
  const save = (kind: string, o: Values) => (v: Values) => (o.id ? put(`/api/catalogs/${kind}/${o.id}`, v) : post(`/api/catalogs/${kind}`, v))
  return (
    <>
      <PageHead title="Áreas y estados" />
      <SettingsTabs />
      {c && <div className="cols">
        <Panel title="Áreas" flush actions={<Button small onClick={() => setArea({ color: '#3b6ea8', active: true })}>Añadir área</Button>}><Table rows={c.areas} caption="Áreas" columns={[{ key: 'name', label: 'Área', render: (a) => <Dot color={a.color}>{a.name}</Dot> }, { key: 'active', label: 'Situación', render: state }, { key: 'x', label: '', num: true, render: (a) => <Button small onClick={() => setArea(a)}>Editar</Button> }]} /></Panel>
        <div className="stack wide">
          <Panel title="Estados del expediente" flush actions={<Button small onClick={() => setStatus({ category: 'ABIERTO', position: c.statuses.length + 1, active: true })}>Añadir estado</Button>}><Table rows={c.statuses} caption="Estados" columns={[{ key: 'name', label: 'Estado' }, { key: 'category', label: 'Significa', render: (s) => CATEGORY[s.category] }, { key: 'active', label: 'Situación', render: state }, { key: 'x', label: '', num: true, render: (s) => <Button small onClick={() => setStatus(s)}>Editar</Button> }]} /></Panel>
          <Panel title="Tipos impositivos vigentes" flush><Table rows={c.taxes.map((t) => ({ ...t, id: t.kind + t.name }))} caption="Impuestos" columns={[{ key: 'name', label: 'Tipo' }, { key: 'rate', label: 'Porcentaje', num: true, render: (t) => `${number(t.rate)} %` }, { key: 'legalBasis', label: 'Fundamento', wide: true }]} /></Panel>
        </div>
      </div>}
      {area && <FormModal title={area.id ? 'Editar área' : 'Nueva área'} size="sm" initial={area} fields={[{ name: 'name', label: 'Nombre', required: true }, { name: 'color', label: 'Color del lomo', type: 'color', required: true }, { name: 'active', label: 'En uso', type: 'checkbox' }]} submit="Guardar" done="Área guardada" onClose={() => setArea(null)} onSubmit={save('areas', area)} />}
      {status && <FormModal title={status.id ? 'Editar estado' : 'Nuevo estado'} size="sm" initial={status} fields={[{ name: 'name', label: 'Nombre', required: true }, { name: 'category', label: 'Significa', type: 'select', required: true, options: options(CATEGORY) }, { name: 'position', label: 'Orden', type: 'number', min: 0, required: true }, { name: 'active', label: 'En uso', type: 'checkbox' }]} submit="Guardar" done="Estado guardado" onClose={() => setStatus(null)} onSubmit={save('statuses', status)} />}
    </>
  )
}

type Cal = { id: string; scope: string; name: string; source: string; years: number[]; own: boolean; days: { day: string; name: string }[] }
export function Calendars() {
  const q = useApi<Cal[]>('/api/calendars')
  const [create, setCreate] = useState(false)
  const [remove, setRemove] = useState<Cal | null>(null)
  const [open, setOpen] = useState<Cal | null>(null)
  const { run } = useAct()
  return (
    <>
      <PageHead title="Fiestas locales" note="Añada las fiestas de cada partido judicial tal como las publica su boletín. Las nacionales y autonómicas ya están cargadas."><Button kind="primary" onClick={() => setCreate(true)}>Añadir municipio</Button></PageHead>
      <SettingsTabs />
      <Panel flush><Load q={q}>{(l) => <Table rows={l.toSorted((a, b) => Number(b.own) - Number(a.own))} caption="Calendarios" columns={[{ key: 'name', label: 'Calendario', render: (c) => <button className="link" onClick={() => setOpen(c)}>{c.name}</button> }, { key: 'years', label: 'Años', render: (c) => c.years.join(' y ') }, { key: 'days', label: 'Días', num: true, render: (c) => c.days?.length ?? 0 }, { key: 'source', label: 'Fuente', wide: true, hide: 'sm' }, { key: 'x', label: '', num: true, render: (c) => c.own && <Button small onClick={() => setRemove(c)}>Eliminar</Button> }]} />}</Load></Panel>
      {open && <Dialog title={open.name} size="sm" onClose={() => setOpen(null)}><ul className="items">{open.days.map((d) => <li key={d.day}><div>{d.name}</div><span>{date(d.day)}</span></li>)}</ul></Dialog>}
      {create && <FormModal title="Fiestas locales" fields={[{ name: 'name', label: 'Municipio', required: true }, { name: 'source', label: 'Fuente', required: true, placeholder: 'Boletín, número y fecha' }, { name: 'list', label: 'Fiestas', type: 'textarea', rows: 5, required: true, placeholder: '15/05/2027 San Isidro\n09/11/2027 La Almudena', hint: 'Una por línea: fecha y nombre.' }]} submit="Guardar calendario" done="Calendario guardado" onClose={() => setCreate(false)}
        onSubmit={(v) => { const days = String(v.list).split('\n').map((x) => x.trim()).filter(Boolean).map((x) => { const m = /^(\d{1,2})\/(\d{1,2})\/(\d{4})\s+(.+)$/.exec(x); if (!m) throw Object.assign(new Error(), { fields: { list: `No se entiende la línea «${x}»` } }); return { day: `${m[3]}-${m[2].padStart(2, '0')}-${m[1].padStart(2, '0')}`, name: m[4] } }); return post('/api/calendars', { name: v.name, source: v.source, days }) }} />}
      {remove && <Confirm title="Eliminar calendario" action="Eliminar" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/calendars/' + remove.id), 'Calendario eliminado')}><p>{remove.name}. Los plazos ya calculados no cambian.</p></Confirm>}
    </>
  )
}

type Template = { id: string; kind: string; name: string; body: string; updatedAt: string }
export function Templates() {
  const q = useApi<Template[]>('/api/templates')
  const [edit, setEdit] = useState<Template | null>(null)
  return (
    <>
      <PageHead title="Plantillas" note="Las usan las hojas de encargo, los borradores y los documentos generados." />
      <SettingsTabs />
      <Panel flush><Load q={q}>{(l) => <Table rows={l} caption="Plantillas" columns={[{ key: 'name', label: 'Plantilla', wide: true, render: (t) => <button className="link" onClick={() => setEdit(t)}>{t.name}</button> }, { key: 'updatedAt', label: 'Último cambio', render: (t) => date(t.updatedAt) }]} />}</Load></Panel>
      {edit && <FormModal title="Editar plantilla" size="lg" initial={edit} fields={[{ name: 'name', label: 'Nombre', required: true }, { name: 'body', label: 'Texto', type: 'textarea', rows: 18, required: true, hint: 'Lo que está entre llaves dobles, como {{cliente}}, se rellena con los datos del expediente.' }]} submit="Guardar plantilla" done="Plantilla guardada" onClose={() => setEdit(null)} onSubmit={(v) => put('/api/templates/' + edit.id, v)} />}
    </>
  )
}

export function AiSettings() {
  const q = useApi<{ provider: string; anonymize: boolean; providers: { name: string; model: string; available: boolean; external: boolean }[] }>('/api/ai/status')
  const { refresh } = useAuth()
  const { run } = useAct()
  const save = async (provider: string, anonymize: boolean) => { await run(() => put('/api/ai/config', { provider, anonymize }), 'Configuración guardada'); refresh() }
  return (
    <>
      <PageHead title="Inteligencia artificial" />
      <SettingsTabs />
      <Load q={q}>{(s) => (
        <div className="stack wide">
          <Panel title="Motor">
            <div className="stack" role="radiogroup" aria-label="Motor de IA">{s.providers.map((p) => <label key={p.name} className="row" style={{ alignItems: 'flex-start', flexWrap: 'nowrap' }}><input type="radio" name="provider" style={{ marginTop: 4 }} checked={s.provider === p.name} disabled={!p.available} onChange={() => save(p.name, s.anonymize)} /><span><strong>{PROVIDER[p.name]}</strong> {!p.available && <Badge>Sin configurar</Badge>}<br /><span className="muted">{p.name === 'LOCAL' ? 'Busca, extrae datos y rellena plantillas en este servidor. No envía nada fuera y no es un modelo generativo.' : `${p.model ? `Modelo ${p.model}. ` : ''}${p.external ? 'Los fragmentos necesarios se envían a este proveedor.' : 'Funciona en este mismo servidor: nada sale fuera.'} ${p.available ? '' : 'La clave se pone en el servidor.'}`}</span></span></label>)}</div>
          </Panel>
          <Panel title="Protección de datos"><label className="row" style={{ alignItems: 'flex-start', flexWrap: 'nowrap' }}><input type="checkbox" style={{ marginTop: 4 }} checked={s.anonymize} onChange={(e) => save(s.provider, e.target.checked)} /><span><strong>Sustituir los datos personales antes de enviarlos</strong><br /><span className="muted">Nombres, NIF, correos, teléfonos, cuentas y direcciones se cambian por marcas y se restituyen en la respuesta.</span></span></label>{!s.anonymize && <div style={{ marginTop: 12 }}><Notice tone="amber">Con un proveedor externo, los datos personales de sus clientes saldrán del servidor.</Notice></div>}</Panel>
        </div>
      )}</Load>
    </>
  )
}

type Sess = { id: string; ip: string; userAgent: string; createdAt: string; lastSeenAt: string; current: boolean }
export function Account() {
  const s = useSession()
  const { refresh } = useAuth()
  const { run } = useAct()
  const sessions = useApi<Sess[]>('/api/auth/sessions')
  const log = useApi<Access[]>('/api/auth/access-log')
  const [setup, setSetup] = useState<{ secret: string; uri: string }>()
  const [codes, setCodes] = useState<string[]>()
  const [off, setOff] = useState(false)
  const [n, setN] = useState(0)
  return (
    <>
      <PageHead title="Mi cuenta" note={s.user.email} />
      {!s.user.portal && <SettingsTabs />}
      <div className="cols">
        <Panel title="Datos personales"><Form initial={{ fullName: s.user.name, phone: s.phone }} fields={[{ name: 'fullName', label: 'Nombre', required: true, autoComplete: 'name' }, { name: 'phone', label: 'Teléfono', type: 'tel', autoComplete: 'tel' }]} submit="Guardar" onSubmit={async (v) => { await put('/api/auth/profile', v); toast('Datos guardados'); refresh() }} />
          {!s.emailVerified && <div className="stack" style={{ marginTop: 14 }}><Notice tone="amber">Su correo está sin verificar.</Notice><div><Button onClick={() => run(() => post('/api/auth/verify-email/send'), 'Le hemos preparado un enlace de verificación')}>Enviar enlace de verificación</Button></div></div>}</Panel>
        <Panel title="Contraseña"><Form key={n} fields={[{ name: 'current', label: 'Contraseña actual', type: 'password', required: true, autoComplete: 'current-password' }, { name: 'password', label: 'Contraseña nueva', type: 'password', required: true, autoComplete: 'new-password', hint: 'Mínimo 12 caracteres. Se cerrarán sus otras sesiones.' }]} submit="Cambiar contraseña" onSubmit={async (v) => { await post('/api/auth/password/change', v); toast('Contraseña cambiada'); setN(n + 1); sessions.refetch() }} /></Panel>
        <Panel title="Verificación en dos pasos">{s.mfaEnabled ? <div className="stack"><p>Activada. Al entrar se pide un código de su teléfono.</p><div><Button onClick={() => setOff(true)}>Desactivar</Button></div></div> : <div className="stack"><p>Añade un código de su teléfono a la contraseña. Muy recomendable si trabaja con datos de clientes.</p><div><Button kind="primary" onClick={async () => { const r = await run(() => post<{ secret: string; uri: string }>('/api/auth/mfa/setup')); if (r) setSetup(r) }}>Activar</Button></div></div>}</Panel>
        <Panel title="Sesiones abiertas" actions={<Button small onClick={() => run(() => api('/api/auth/sessions', { method: 'DELETE' }), 'Las demás sesiones se han cerrado')}>Cerrar las demás</Button>}><Load q={sessions} rows={2}>{(l) => <ul className="items">{l.map((x) => <li key={x.id}><div>{browser(x.userAgent)} {x.current && <Badge tone="green">Esta</Badge>}<small>{x.ip}. Última actividad: {dateTime(x.lastSeenAt)}</small></div>{!x.current && <Button small onClick={() => run(() => del('/api/auth/sessions/' + x.id), 'Sesión cerrada')}>Cerrar</Button>}</li>)}</ul>}</Load></Panel>
      </div>
      <div style={{ marginTop: 18 }}><Panel title="Últimos accesos" flush><Load q={log}>{(l) => <AccessTable rows={l} />}</Load></Panel></div>
      {setup && <FormModal title="Activar la verificación en dos pasos" intro={<div className="stack"><p>1. En su aplicación de autenticación, añada una cuenta con esta clave o <a href={setup.uri}>ábrala directamente</a> si está en el teléfono.</p><p className="token">{setup.secret.replace(/(.{4})/g, '$1 ').trim()}</p><p>2. Escriba el código de seis cifras que muestra.</p></div>} fields={[{ name: 'code', label: 'Código', required: true, autoComplete: 'one-time-code' }]} submit="Activar" onClose={() => setSetup(undefined)} onSubmit={async (v) => { setCodes((await post<{ recoveryCodes: string[] }>('/api/auth/mfa/enable', v)).recoveryCodes); refresh() }} />}
      {codes && <Dialog title="Guarde sus códigos de recuperación" onClose={() => setCodes(undefined)}><p>Cada uno sirve una vez si pierde el teléfono. No volverán a mostrarse.</p><p className="token" style={{ whiteSpace: 'pre' }}>{codes.join('\n')}</p><footer><Button onClick={() => navigator.clipboard.writeText(codes.join('\n'))}>Copiar</Button><Button kind="primary" onClick={() => setCodes(undefined)}>Ya los he guardado</Button></footer></Dialog>}
      {off && <FormModal title="Desactivar la verificación en dos pasos" size="sm" fields={[{ name: 'password', label: 'Contraseña', type: 'password', required: true, autoComplete: 'current-password' }]} submit="Desactivar" done="Verificación desactivada" onClose={() => setOff(false)} onSubmit={async (v) => { await post('/api/auth/mfa/disable', v); refresh() }} />}
    </>
  )
}

import { useState } from 'react'
import { post, put } from '../lib/api'
import { dateTime, sentence } from '../lib/format'
import { useAct, useApi, useFilters, useStaff, type Page } from '../lib/hooks'
import { ACCESS, AUDIT, ENTITY, options, ORIGIN } from '../lib/labels'
import { useCan, useSession } from '../lib/session'
import { Avatar, Badge, Button, Dialog, Empty, FilterDate, FilterSelect, Filters, List, Load, Menu, Notice, PageHead, Panel, Table, Tabs } from '../ui'
import { FormModal, type Field, type Values } from '../ui/form'
import { AuditChanges } from './audit'
import { SettingsTabs } from './SettingsTabs'

export function AdminTabs() {
  const can = useCan()
  const all: [string, string, string][] = [['/administracion/usuarios', 'Usuarios', 'users.manage'], ['/administracion/roles', 'Roles y permisos', 'users.manage'], ['/administracion/auditoria', 'Auditoría', 'audit.read'], ['/administracion/accesos', 'Accesos', 'audit.read'], ['/administracion/importar', 'Importar', 'imports.manage'], ['/administracion/exportar', 'Exportar', 'exports.run'], ['/administracion/papelera', 'Papelera', 'trash.manage']]
  return <Tabs label="Administración" items={all.filter(([, , p]) => can(p)).map(([a, b]) => [a, b])} />
}

type User = Values & { id: string; name: string; email: string; roleCode: string; roleName: string; roleId: string; clientId: string | null; clientName: string | null; jobTitle: string | null; color: string | null; active: boolean; pending: boolean; mfaEnabled: boolean; lastLoginAt: string | null }
type Role = { id: string; code: string; name: string; description: string; permissions: string[]; members: number }

export function Users() {
  const q = useApi<User[]>('/api/users')
  const roles = useApi<Role[]>('/api/roles').data ?? []
  const s = useSession()
  const { run } = useAct()
  const [invite, setInvite] = useState(false)
  const [edit, setEdit] = useState<User | null>(null)
  const [link, setLink] = useState('')
  const portal = (v: Values) => roles.find((r) => r.id === v.roleId)?.code === 'CLIENTE'
  const member: Field[] = [{ name: 'jobTitle', label: 'Cargo', half: true, show: (v) => !portal(v) }, { name: 'barNumber', label: 'Número de colegiado', half: true, show: (v) => !portal(v) }, { name: 'hourlyRate', label: 'Tarifa por hora (€)', type: 'number', min: 0, step: '0.01', half: true, show: (v) => !portal(v) }]
  const body = (u: User, active: boolean) => ({ roleId: u.roleId, jobTitle: u.jobTitle, barNumber: u.barNumber, hourlyRate: u.hourlyRate, color: u.color, active })
  const invited = (r: { link?: string }) => { if (r?.link) setLink(r.link) }
  return (
    <>
      <PageHead title="Usuarios"><Button kind="primary" onClick={() => setInvite(true)}>Invitar</Button></PageHead>
      <AdminTabs />
      <Panel flush><Load q={q}>{(l) => <Table rows={l} caption="Usuarios" columns={[
        { key: 'name', label: 'Persona', wide: true, render: (u) => <div className="row" style={{ flexWrap: 'nowrap' }}><Avatar name={u.name} color={u.color ?? undefined} /><div>{u.name}<br /><small className="muted">{u.email}</small></div></div> }, { key: 'roleName', label: 'Rol', render: (u) => <>{u.roleName}<small>{u.clientName ?? u.jobTitle}</small></> },
        { key: 'mfaEnabled', label: 'Dos pasos', hide: 'sm', render: (u) => (u.mfaEnabled ? 'Activada' : 'No') }, { key: 'lastLoginAt', label: 'Último acceso', hide: 'sm', render: (u) => dateTime(u.lastLoginAt) || 'Nunca' }, { key: 'active', label: 'Situación', render: (u) => <Badge tone={!u.active ? 'red' : u.pending ? 'amber' : 'green'}>{!u.active ? 'Desactivado' : u.pending ? 'Invitado' : 'Activo'}</Badge> },
        { key: 'x', label: '', render: (u) => <Menu label={'Acciones de ' + u.name} items={[{ text: 'Editar', run: () => setEdit(u) }, u.pending && u.active && { text: 'Reenviar invitación', run: async () => invited((await run(() => post<{ link?: string }>(`/api/users/${u.id}/resend`), 'Invitación renovada')) ?? {}) }, u.id !== s.user.id && { text: u.active ? 'Desactivar acceso' : 'Activar acceso', danger: u.active, run: () => run(() => put('/api/users/' + u.id, body(u, !u.active)), u.active ? 'Acceso desactivado' : 'Acceso activado') }]} /> },
      ]} />}</Load></Panel>
      {invite && <FormModal title="Invitar a una persona" fields={[{ name: 'fullName', label: 'Nombre', required: true }, { name: 'email', label: 'Correo', type: 'email', required: true }, { name: 'roleId', label: 'Rol', type: 'select', required: true, options: roles.map((r) => [r.id, r.name]) }, { name: 'clientId', label: 'Cliente', type: 'client', required: true, show: portal }, ...member]} submit="Enviar invitación" done="Invitación creada" onClose={() => setInvite(false)} onSubmit={async (v) => { invited(await post('/api/users/invite', v)) }} />}
      {edit && <FormModal title={edit.name} initial={edit} fields={[{ name: 'roleId', label: 'Rol', type: 'select', required: true, options: roles.filter((r) => (r.code === 'CLIENTE') === !!edit.clientId).map((r) => [r.id, r.name]) }, ...member, { name: 'color', label: 'Color en la agenda', type: 'color', half: true, show: (v) => !portal(v) }]} submit="Guardar cambios" done="Usuario actualizado" onClose={() => setEdit(null)} onSubmit={(v) => put('/api/users/' + edit.id, body({ ...edit, ...v } as User, edit.active))} />}
      {link && <Dialog title="Enlace de activación" onClose={() => setLink('')}><p>El correo está en modo demostración y no sale del servidor. Entregue este enlace a la persona invitada.</p><p className="token">{link}</p><footer><Button kind="primary" onClick={() => navigator.clipboard.writeText(link)}>Copiar enlace</Button></footer></Dialog>}
    </>
  )
}

export function Roles() {
  const q = useApi<Role[]>('/api/roles')
  const names = useApi<Record<string, string>>('/api/permissions')
  const [id, setId] = useState('')
  const [draft, setDraft] = useState<Set<string> | null>(null)
  const { run, busy } = useAct()
  return (
    <>
      <PageHead title="Roles y permisos" note="Los permisos se comprueban en el servidor en cada operación." />
      <AdminTabs />
      <Load q={q}>{(roles) => {
        const r = roles.find((x) => x.id === id) ?? roles[0]
        const set = draft ?? new Set(r.permissions)
        const fixed = r.code === 'ADMIN' || r.code === 'CLIENTE'
        return (
          <div className="cols main">
            <Panel title={r.name} actions={!fixed && <><Button disabled={!draft} onClick={() => setDraft(null)}>Deshacer</Button><Button kind="primary" disabled={!draft} busy={busy} onClick={async () => { await run(() => put(`/api/roles/${r.id}/permissions`, { permissions: [...set] }), 'Permisos guardados'); setDraft(null) }}>Guardar permisos</Button></>}>
              <p className="muted" style={{ marginBottom: 12 }}>{r.description}</p>
              {fixed && <Notice>{r.code === 'ADMIN' ? 'Quien administra tiene todos los permisos: así el despacho nunca queda sin control.' : 'Los clientes solo ven su portal.'}</Notice>}
              {!fixed && <Load q={names}>{(all) => <div className="checks" style={{ maxHeight: 'none', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))' }}>{Object.entries(all).map(([k, l]) => <label key={k}><input type="checkbox" checked={set.has(k)} onChange={(e) => { const n = new Set(set); if (e.target.checked) n.add(k); else n.delete(k); setDraft(n) }} />{l}</label>)}</div>}</Load>}
            </Panel>
            <Panel title="Roles"><ul className="items">{roles.map((x) => <li key={x.id}><button className="link" aria-current={x.id === r.id || undefined} style={{ fontWeight: x.id === r.id ? 600 : 400 }} onClick={() => { setId(x.id); setDraft(null) }}>{x.name}</button><small>{x.members === 1 ? '1 persona' : `${x.members} personas`}</small></li>)}</ul></Panel>
          </div>
        )
      }}</Load>
    </>
  )
}

type Audit = { id: number; userName: string | null; action: string; entityType: string; summary: string; changes: unknown; origin: string; ip: string | null; at: string }
export function AuditLog() {
  const { query } = useFilters()
  const q = useApi<Page<Audit>>('/api/audit' + query(), { keep: true })
  const staff = useStaff()
  const [open, setOpen] = useState<unknown>(null)
  return (
    <>
      <PageHead title="Auditoría" note="Registro de solo escritura: nadie puede modificarlo ni borrarlo desde la aplicación." />
      <AdminTabs />
      <Filters><FilterSelect name="userId" label="Persona" options={staff.map((s) => [s.id, s.name])} /><FilterSelect name="entityType" label="Sobre" options={options(ENTITY)} /><FilterSelect name="action" label="Operación" options={options(AUDIT)} /><FilterDate name="from" label="Desde" /><FilterDate name="to" label="Hasta" /></Filters>
      <Panel flush><List q={q} caption="Auditoría" empty={<Empty title="Sin registros" />} columns={[{ key: 'at', label: 'Fecha', render: (a) => dateTime(a.at) }, { key: 'summary', label: 'Qué ocurrió', wide: true, render: (a) => <>{a.summary}<small>{ENTITY[a.entityType] ?? sentence(a.entityType)}: {(AUDIT[a.action] ?? sentence(a.action)).toLowerCase()}</small></> }, { key: 'userName', label: 'Quién', render: (a) => a.userName ?? 'Sistema' }, { key: 'origin', label: 'Origen', hide: 'sm', render: (a) => ORIGIN[a.origin] ?? a.origin }, { key: 'ip', label: 'IP', hide: 'md' }, { key: 'x', label: '', render: (a) => !!a.changes && <button className="link" onClick={() => setOpen(a.changes)}>Ver cambios</button> }]} /></Panel>
      {open !== null && <Dialog title="Cambios" onClose={() => setOpen(null)}><AuditChanges changes={open} /></Dialog>}
    </>
  )
}

export type Access = { id?: number; email?: string; event: string; success: boolean; ip: string | null; userAgent: string | null; at: string }
export const AccessTable = ({ rows, who }: { rows: Access[]; who?: boolean }) => <Table rows={rows.map((r, i) => ({ ...r, id: r.id ?? i }))} caption="Accesos" columns={[{ key: 'at', label: 'Fecha', render: (a) => dateTime(a.at) }, ...(who ? [{ key: 'email', label: 'Cuenta' }] : []), { key: 'event', label: 'Operación', render: (a: Access) => ACCESS[a.event] ?? sentence(a.event) }, { key: 'success', label: 'Resultado', render: (a: Access) => <Badge tone={a.success ? 'green' : 'red'}>{a.success ? 'Correcto' : 'Rechazado'}</Badge> }, { key: 'ip', label: 'IP', hide: 'sm' as const }, { key: 'userAgent', label: 'Navegador', hide: 'md' as const, wide: true, render: (a: Access) => browser(a.userAgent) }]} />
export const browser = (ua: string | null) => {
  if (!ua) return ''
  const b = /Edg\//.test(ua) ? 'Edge' : /Firefox\//.test(ua) ? 'Firefox' : /Chrome\//.test(ua) ? 'Chrome' : /Safari\//.test(ua) ? 'Safari' : ua.split(' ')[0]
  const o = /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS' : /Windows/.test(ua) ? 'Windows' : /Mac/.test(ua) ? 'macOS' : /Linux/.test(ua) ? 'Linux' : ''
  return o ? `${b} en ${o}` : b
}

export function AccessLog() {
  const q = useApi<Access[]>('/api/access-log')
  return <><PageHead title="Accesos" note="Los 200 más recientes." /><AdminTabs /><Panel flush><Load q={q}>{(l) => <AccessTable rows={l} who />}</Load></Panel></>
}

type Integration = { code: string; name: string; state: string; detail: string }
type WhatsApp = { enabled: boolean; phoneNumberId: string | null; apiVersion: string | null; hasSecret: boolean; lastError: string | null; webhookUrl: string | null }
const STATE: Record<string, [string, 'green' | 'amber' | 'neutral' | 'blue']> = { ACTIVA: ['Activa', 'green'], CONFIGURABLE: ['Se puede configurar', 'blue'], SERVIDOR: ['Se activa en el servidor', 'blue'], SIMULADA: ['Demostración', 'amber'], NO_DISPONIBLE: ['No disponible', 'neutral'] }
export function Integrations() {
  const q = useApi<{ items: Integration[]; whatsapp: WhatsApp }>('/api/integrations')
  const [edit, setEdit] = useState(false)
  return (
    <>
      <PageHead title="Integraciones" note="Solo aparece como activa la que funciona de verdad con sus credenciales." />
      <SettingsTabs />
      <Load q={q}>{({ items, whatsapp: w }) => <>
        <Panel flush><Table rows={items.map((x) => ({ ...x, id: x.code }))} caption="Integraciones" columns={[{ key: 'name', label: 'Integración', wide: true, render: (x) => <>{x.name}<small>{x.detail}</small></> }, { key: 'state', label: 'Situación', render: (x) => <Badge tone={STATE[x.state]?.[1]}>{STATE[x.state]?.[0] ?? x.state}</Badge> }, { key: 'x', label: '', render: (x) => x.code === 'WHATSAPP' && <Button small onClick={() => setEdit(true)}>Configurar</Button> }]} /></Panel>
        {edit && <FormModal title="WhatsApp Business (API oficial de Meta)" initial={{ ...w, apiVersion: w.apiVersion ?? 'v23.0' }} intro={<><p className="muted">Los secretos se guardan cifrados y no vuelven a mostrarse.</p>{w.webhookUrl && <p className="token">Dirección para Meta: {w.webhookUrl}</p>}{w.lastError && <Notice tone="red">{w.lastError}</Notice>}</>}
          fields={[{ name: 'enabled', label: 'Activada', type: 'checkbox' }, { name: 'phoneNumberId', label: 'Identificador del número', half: true }, { name: 'apiVersion', label: 'Versión de la API', half: true }, { name: 'token', label: 'Token de acceso', type: 'password', autoComplete: 'new-password', hint: w.hasSecret ? 'Déjelo vacío para conservar el actual.' : undefined }, { name: 'appSecret', label: 'Secreto de la aplicación', type: 'password', autoComplete: 'new-password' }, { name: 'verifyToken', label: 'Token de verificación', type: 'password', autoComplete: 'new-password' }]} submit="Guardar" done="Integración guardada" onClose={() => setEdit(false)} onSubmit={(v) => put('/api/integrations/whatsapp', v)} />}
      </>}</Load>
    </>
  )
}

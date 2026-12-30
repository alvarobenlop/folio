import { useState } from 'react'
import { Link } from 'react-router'
import { api, del, download, post, put } from '../lib/api'
import { date, dateTime } from '../lib/format'
import { useAct, useApi, useFilters, type Page } from '../lib/hooks'
import { AI_REQUEST, DRAFT, DRAFT_STATUS, options, ORIGIN, PROVIDER, sentence } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Empty, FilterSelect, Filters, List, Load, Notice, PageHead, Panel, Ref, Table } from '../ui'
import { Form, FormModal, type Values } from '../ui/form'
import { AiTabs, Proposal, type Action } from './Assistant'

export function Actions() {
  const [all, setAll] = useState(false)
  const q = useApi<Action[]>('/api/ai/actions?pending=' + !all)
  return (
    <>
      <PageHead title="Propuestas" note="Lo que el asistente o una conexión MCP quiere hacer. Nada se ejecuta sin su confirmación." />
      <AiTabs />
      <Filters><label className="inline"><input type="checkbox" style={{ width: 17 }} checked={all} onChange={(e) => setAll(e.target.checked)} />Ver también las ya resueltas</label></Filters>
      <Load q={q}>{(l) => l.length === 0 ? <Panel><Empty title="No hay propuestas pendientes" /></Panel> : <div className="stack">{l.map((a) => <div key={a.id}><small className="muted">{ORIGIN[a.origin]}, {dateTime(a.createdAt)}</small><Proposal a={a} /></div>)}</div>}</Load>
    </>
  )
}

type Draft = { id: string; caseId: string; caseReference: string; kind: string; title: string; content: string; status: string; provider: string; anonymized: boolean; documentId: string | null; createdByName: string | null; createdAt: string; reviewedByName: string | null; reviewedAt: string | null }
export function DraftForm({ onClose, caseId, caseLabel, onCreated }: { onClose: () => void; caseId?: string; caseLabel?: string; onCreated?: (id: string) => void }) {
  return <FormModal title="Redactar borrador" intro={<p className="muted">Parte de los datos del expediente y de la plantilla del despacho. Después usted lo revisa, corrige y aprueba.</p>} initial={{ caseId, kind: 'COMUNICACION' }} fields={[{ name: 'caseId', label: 'Expediente', type: 'case', required: true, initialLabel: caseLabel }, { name: 'kind', label: 'Tipo', type: 'select', required: true, options: options(DRAFT) }, { name: 'instructions', label: 'Indicaciones', type: 'textarea', rows: 5, max: 4000 }]} submit="Preparar borrador" done="Borrador preparado" onClose={onClose} onSubmit={async (v) => { const r = await post<{ id: string }>('/api/ai/drafts', v); onCreated?.(r.id) }} />
}

export function DraftList({ caseId, open: first }: { caseId?: string; open?: string }) {
  const q = useApi<Draft[]>('/api/ai/drafts' + (caseId ? '?caseId=' + caseId : ''))
  const [id, setId] = useState('')
  const d = q.data?.find((x) => x.id === (id || first))
  return (
    <>
      <Load q={q} rows={3}>{(l) => l.length === 0 ? <p className="muted" style={{ padding: caseId ? 0 : 18 }}>Sin borradores.</p> : <Table rows={l} caption="Borradores" columns={[{ key: 'title', label: 'Borrador', wide: true, render: (x) => <><button className="link" onClick={() => setId(x.id)}>{x.title}</button><small>{DRAFT[x.kind]}</small></> }, ...(caseId ? [] : [{ key: 'case', label: 'Expediente', render: (x: Draft) => <Link to={`/expedientes/${x.caseId}/ia`}><Ref>{x.caseReference}</Ref></Link> }]), { key: 'status', label: 'Estado', render: (x) => <Badge code={x.status}>{DRAFT_STATUS[x.status]}</Badge> }, { key: 'createdAt', label: 'Creado', hide: 'sm', render: (x) => <>{date(x.createdAt)}<small>{x.createdByName}</small></> }]} />}</Load>
      {d && <DraftDialog key={d.id} d={d} onClose={() => setId('')} />}
    </>
  )
}

function DraftDialog({ d, onClose }: { d: Draft; onClose: () => void }) {
  const { run, busy } = useAct()
  const [title, setTitle] = useState(d.title)
  const [content, setContent] = useState(d.content)
  const open = d.status === 'BORRADOR'
  const dirty = title !== d.title || content !== d.content
  const save = () => put(`/api/ai/drafts/${d.id}`, { title, content })
  return (
    <Dialog title={DRAFT[d.kind]} size="lg" onClose={onClose}>
      <Notice tone={open ? 'amber' : 'neutral'}>{open ? `Borrador preparado por ${PROVIDER[d.provider] ?? d.provider}${d.anonymized ? ', con los datos personales sustituidos durante la consulta' : ''}. Revíselo entero antes de aprobarlo.` : `${DRAFT_STATUS[d.status]} por ${d.reviewedByName}, ${dateTime(d.reviewedAt)}.`}</Notice>
      {open ? <><div className="field"><label htmlFor="d-title">Título</label><input id="d-title" value={title} onChange={(e) => setTitle(e.target.value)} /></div><div className="field"><label htmlFor="d-text">Texto</label><textarea id="d-text" rows={18} value={content} onChange={(e) => setContent(e.target.value)} /></div></> : <p className="prose">{d.content}</p>}
      <footer>
        {(['pdf', 'docx'] as const).map((f) => <Button key={f} onClick={() => run(async () => { if (dirty) await save(); await download(`/api/ai/drafts/${d.id}/export?format=${f}`) })}>{f === 'pdf' ? 'PDF' : 'Word'}</Button>)}
        {open && <><Button onClick={async () => { await run(() => post(`/api/ai/drafts/${d.id}/discard`), 'Borrador descartado'); onClose() }}>Descartar</Button><Button disabled={!dirty} busy={busy} onClick={() => run(save, 'Cambios guardados')}>Guardar</Button><Button kind="primary" busy={busy} onClick={async () => { const ok = await run(async () => { if (dirty) await save(); await post(`/api/ai/drafts/${d.id}/approve`); return true }, 'Aprobado y guardado en el expediente'); if (ok) onClose() }}>He revisado el texto, aprobar</Button></>}
      </footer>
    </Dialog>
  )
}

export function Drafts() {
  const [create, setCreate] = useState(false)
  const [last, setLast] = useState('')
  return (
    <>
      <PageHead title="Borradores"><Button kind="primary" onClick={() => setCreate(true)}>Redactar borrador</Button></PageHead>
      <AiTabs />
      <Panel flush><DraftList open={last} key={last} /></Panel>
      {create && <DraftForm onClose={() => setCreate(false)} onCreated={setLast} />}
    </>
  )
}

export function Anonymize() {
  const can = useCan()
  const [out, setOut] = useState<{ text: string; replaced: number; caseId: string }>()
  const [back, setBack] = useState('')
  return (
    <>
      <PageHead title="Seudonimizar texto" note="Sustituye nombres, NIF, correos, teléfonos, cuentas y direcciones por marcas. La correspondencia se guarda cifrada y aparte." />
      <AiTabs />
      <div className="cols">
        <Panel title="Texto original"><Form fields={[{ name: 'caseId', label: 'Expediente', type: 'case', required: true, hint: 'Permite reconocer a las personas del asunto y volver a identificarlas.' }, { name: 'text', label: 'Texto', type: 'textarea', rows: 12, required: true }]} submit="Seudonimizar" onSubmit={async (v) => { setBack(''); setOut({ ...(await post<{ text: string; replaced: number }>('/api/ai/anonymize', v)), caseId: v.caseId }) }} /></Panel>
        <Panel title="Resultado">{!out ? <p className="muted">El texto sustituido aparecerá aquí.</p> : <div className="stack"><p>{out.replaced === 1 ? '1 dato sustituido' : `${out.replaced} datos sustituidos`}</p><p className="prose token" style={{ fontFamily: 'inherit' }}>{out.text}</p><Notice tone="amber">Revise el resultado: un nombre suelto que no figure en el expediente puede no detectarse.</Notice>
          <div className="row"><Button onClick={() => navigator.clipboard.writeText(out.text)}>Copiar</Button>{can('cases.content') && <Button onClick={async () => setBack((await post<{ text: string }>('/api/ai/reidentify', { caseId: out.caseId, text: out.text }).catch((e) => ({ text: e.message }))).text)}>Volver a identificar</Button>}</div>{back && <><h3>Texto reidentificado</h3><p className="prose">{back}</p><small className="muted">Esta operación queda en la auditoría.</small></>}</div>}</Panel>
      </div>
    </>
  )
}

type Req = { id: string; userName: string | null; origin: string; provider: string | null; model: string | null; action: string; tool: string | null; caseReference: string | null; status: string; anonymized: boolean; replacedItems: number; inputTokens: number | null; outputTokens: number | null; durationMs: number | null; confirmation: string | null; error: string | null; createdAt: string }
export function AiLog() {
  const { query } = useFilters()
  const q = useApi<Page<Req>>('/api/ai/requests' + query(), { keep: true })
  return (
    <>
      <PageHead title="Actividad de la IA" note="Quién la usó, para qué y con qué resultado. No guarda el contenido de las consultas." />
      <AiTabs />
      <Filters><FilterSelect name="origin" label="Origen" options={[['ASISTENTE', 'Asistente'], ['MCP', 'Conexión MCP']]} /></Filters>
      <Panel flush><List q={q} caption="Actividad" empty={<Empty title="Sin actividad" />} columns={[{ key: 'createdAt', label: 'Fecha', render: (r) => dateTime(r.createdAt) }, { key: 'action', label: 'Operación', wide: true, render: (r) => <>{AI_REQUEST[r.action] ?? sentence(r.action)}<small>{r.tool ? sentence(r.tool) : ''}{r.error && ` ${r.error}`}</small></> }, { key: 'userName', label: 'Persona' }, { key: 'origin', label: 'Origen', hide: 'sm', render: (r) => ORIGIN[r.origin] }, { key: 'case', label: 'Expediente', hide: 'sm', render: (r) => r.caseReference && <Ref>{r.caseReference}</Ref> }, { key: 'provider', label: 'Motor', hide: 'md', render: (r) => <>{r.provider && (PROVIDER[r.provider] ?? r.provider)}<small>{r.model === '-' ? '' : r.model}</small></> }, { key: 'replacedItems', label: 'Datos sustituidos', num: true, hide: 'md', render: (r) => (r.anonymized ? r.replacedItems : 'No aplica') }, { key: 'durationMs', label: 'Duración', num: true, hide: 'md', render: (r) => (r.durationMs === null ? '' : `${r.durationMs} ms`) }, { key: 'status', label: 'Resultado', render: (r) => <Badge code={r.status}>{r.status === 'OK' ? 'Correcto' : sentence(r.status)}</Badge> }]} /></Panel>
    </>
  )
}

type Conn = { id: string; name: string; userName: string; tokenHint: string; canWrite: boolean; expiresAt: string; lastUsedAt: string | null; revokedAt: string | null; createdAt: string; mine: boolean }
type Tool = { name: string; title: string; description: string; permission: string; write: boolean; allowed: boolean }
export function Mcp() {
  const q = useApi<Conn[]>('/api/mcp-connections')
  const tools = useApi<{ tools: Tool[]; restricted: string[] }>('/api/ai/tools')
  const can = useCan()
  const { run } = useAct()
  const [create, setCreate] = useState(false)
  const [secret, setSecret] = useState<{ token: string; url: string }>()
  const [revoke, setRevoke] = useState<Conn | null>(null)
  const state = (c: Conn) => (c.revokedAt ? 'Revocada' : new Date(c.expiresAt) < new Date() ? 'Caducada' : 'Activa')
  return (
    <>
      <PageHead title="Conexiones MCP" note="Conecte un cliente de IA compatible con sus mismos permisos. Las escrituras siempre quedan como propuestas."><Button kind="primary" onClick={() => setCreate(true)}>Nueva conexión</Button></PageHead>
      <AiTabs />
      <div className="stack wide">
        <Panel title="Conexiones" flush><Load q={q}>{(l) => l.length === 0 ? <Empty title="Sin conexiones" /> : <Table rows={l} caption="Conexiones" columns={[{ key: 'name', label: 'Conexión', render: (c) => <>{c.name}<small>{c.tokenHint}</small></> }, { key: 'userName', label: 'Persona', hide: 'sm' }, { key: 'canWrite', label: 'Alcance', render: (c) => (c.canWrite ? 'Consultar y proponer' : 'Solo consultar') }, { key: 'lastUsedAt', label: 'Último uso', hide: 'sm', render: (c) => dateTime(c.lastUsedAt) || 'Nunca' }, { key: 'expiresAt', label: 'Caduca', hide: 'sm', render: (c) => date(c.expiresAt) }, { key: 'state', label: 'Situación', render: (c) => <Badge tone={state(c) === 'Activa' ? 'green' : 'neutral'}>{state(c)}</Badge> }, { key: 'x', label: '', render: (c) => !c.revokedAt && <div className="row" style={{ flexWrap: 'nowrap' }}>{c.mine && <Button small onClick={async () => { const r = await run(() => post<{ token: string; url: string }>(`/api/mcp-connections/${c.id}/rotate`), 'Token renovado'); if (r) setSecret(r) }}>Renovar token</Button>}<Button small onClick={() => setRevoke(c)}>Revocar</Button></div> }]} />}</Load></Panel>
        <Load q={tools}>{(t) => <>
          <Panel title="Herramientas disponibles para usted" flush><Table rows={t.tools.map((x) => ({ ...x, id: x.name }))} caption="Herramientas" columns={[{ key: 'title', label: 'Herramienta', wide: true, render: (x) => <>{x.title}<small>{x.description}</small></> }, { key: 'write', label: 'Tipo', render: (x) => <Badge tone={x.write ? 'amber' : 'neutral'}>{x.write ? 'Propone cambios' : 'Consulta'}</Badge> }, { key: 'allowed', label: 'Acceso', render: (x) => (x.allowed ? 'Permitida' : 'Sin permiso') }]} /></Panel>
          <Panel title="Lo que la IA nunca puede hacer"><ul style={{ listStyle: 'disc', paddingLeft: 18 }}>{t.restricted.map((r) => <li key={r}>{r}</li>)}</ul></Panel>
          {can('users.manage') && <ToolPermissions tools={t.tools} />}
        </>}</Load>
      </div>
      {create && <FormModal title="Nueva conexión" size="sm" initial={{ days: 90 }} fields={[{ name: 'name', label: 'Nombre', required: true, max: 80, placeholder: 'Mi portátil' }, { name: 'days', label: 'Caduca en (días)', type: 'number', min: 1, max: 365, required: true }, { name: 'canWrite', label: 'Puede proponer cambios', type: 'checkbox', hint: 'Usted tendrá que confirmarlos en Folio.' }]} submit="Crear conexión" onClose={() => setCreate(false)} onSubmit={async (v) => setSecret(await post('/api/mcp-connections', v))} />}
      {secret && <Dialog title="Guarde este token" onClose={() => setSecret(undefined)}><p>Es la única vez que se muestra. Quien lo tenga podrá consultar Folio con sus permisos.</p><p className="lbl">Dirección</p><p className="token">{secret.url}</p><p className="lbl">Token</p><p className="token">{secret.token}</p><footer><Button onClick={() => navigator.clipboard.writeText(secret.token)}>Copiar token</Button><Button kind="primary" onClick={() => setSecret(undefined)}>Ya lo he guardado</Button></footer></Dialog>}
      {revoke && <Confirm title="Revocar conexión" action="Revocar" danger onClose={() => setRevoke(null)} onConfirm={() => run(() => del('/api/mcp-connections/' + revoke.id), 'Conexión revocada')}><p>{revoke.name} dejará de funcionar en este momento.</p></Confirm>}
    </>
  )
}

function ToolPermissions({ tools }: { tools: Tool[] }) {
  const roles = useApi<(Values & { id: string; name: string; code: string; permissions: string[] })[]>('/api/roles').data?.filter((r) => r.code !== 'CLIENTE' && r.permissions.includes('ai.use')) ?? []
  const denied = useApi<{ roleId: string; tool: string }[]>('/api/ai/tool-permissions').data ?? []
  const { run } = useAct()
  return (
    <Panel title="Herramientas por rol" flush><div className="table-wrap"><table>
      <thead><tr><th>Herramienta</th>{roles.map((r) => <th key={r.id}>{r.name}</th>)}</tr></thead>
      <tbody>{tools.map((t) => <tr key={t.name}><td>{t.title}</td>{roles.map((r) => { const has = r.permissions.includes(t.permission); const off = denied.some((d) => d.roleId === r.id && d.tool === t.name); return <td key={r.id}><input type="checkbox" aria-label={`${t.title} para ${r.name}`} disabled={!has} checked={has && !off} title={has ? undefined : 'El rol no tiene el permiso necesario'} onChange={(e) => run(() => api('/api/ai/tool-permissions', { method: 'PUT', body: { roleId: r.id, tool: t.name, allowed: e.target.checked } }), 'Permiso actualizado')} /></td> })}</tr>)}</tbody>
    </table></div></Panel>
  )
}

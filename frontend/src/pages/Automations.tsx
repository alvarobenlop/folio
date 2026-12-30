import { Plus } from 'lucide-react'
import { useState } from 'react'
import { del, post, put } from '../lib/api'
import { dateTime } from '../lib/format'
import { useAct, useApi, useStaff } from '../lib/hooks'
import { options, PRIORITY } from '../lib/labels'
import { Badge, Button, Confirm, Empty, Load, Menu, PageHead, Panel, Table } from '../ui'
import { Form, type Values } from '../ui/form'
import { Dialog } from '../ui'
import { toast } from '../ui/toast'
import { useRefresh } from '../lib/hooks'

type Cond = { field: string; op: string; value: string }
type Act = { type: string; title?: string; priority?: string; dueInDays?: number | string; assigneeId?: string }
type Rule = { id: string; name: string; event: string; conditions: Cond[]; actions: Act[]; active: boolean; ownerId: string | null; ownerName: string | null; executions: number; lastRun: string | null }
type Data = { events: Record<string, string>; actions: Record<string, string>; rules: Rule[] }
const OPS: [string, string][] = [['IGUAL', 'es'], ['DISTINTO', 'no es'], ['CONTIENE', 'contiene']]
const FIELDS: Record<string, [string, string][]> = { CLIENTE_CREADO: [['kind', 'Tipo de cliente (código)']], EXPEDIENTE_ABIERTO: [['area', 'Área']] }
const RESULT: Record<string, string> = { OK: 'Hecha', OMITIDA: 'No se cumplían las condiciones', ERROR: 'Con error', EN_CURSO: 'En curso' }

export function Automations() {
  const q = useApi<Data>('/api/automations')
  const log = useApi<{ id: string; ruleName: string; event: string; status: string; detail: string | null; createdAt: string }[]>('/api/automations/executions')
  const { run } = useAct()
  const [edit, setEdit] = useState<Rule | 'new' | null>(null)
  const [remove, setRemove] = useState<Rule | null>(null)
  const input = (r: Rule, active: boolean) => ({ name: r.name, event: r.event, conditions: r.conditions, actions: r.actions, ownerId: r.ownerId, active })
  return (
    <>
      <PageHead title="Automatizaciones" note="Preparan trabajo cuando ocurre algo. Nunca envían mensajes a clientes ni emiten facturas."><Button kind="primary" onClick={() => setEdit('new')}><Plus size={17} aria-hidden />Nueva automatización</Button></PageHead>
      <Load q={q}>{(d) => (
        <div className="stack wide">
          <Panel flush>{d.rules.length === 0 ? <Empty title="Sin automatizaciones" /> : <Table rows={d.rules} caption="Automatizaciones" columns={[{ key: 'name', label: 'Automatización', wide: true, render: (r) => <><button className="link" onClick={() => setEdit(r)}>{r.name}</button><small>{d.events[r.event]}</small></> }, { key: 'actions', label: 'Qué hace', wide: true, hide: 'sm', render: (r) => [...new Set(r.actions.map((a) => d.actions[a.type]))].map((l) => { const n = r.actions.filter((a) => d.actions[a.type] === l).length; return n > 1 ? `${l} (${n})` : l }).join(', ') }, { key: 'executions', label: 'Veces', num: true, hide: 'sm' }, { key: 'lastRun', label: 'Última vez', hide: 'md', render: (r) => dateTime(r.lastRun) }, { key: 'active', label: 'Activa', render: (r) => <input type="checkbox" role="switch" aria-label={`Activar ${r.name}`} checked={r.active} onChange={(e) => run(() => put('/api/automations/' + r.id, input(r, e.target.checked)), e.target.checked ? 'Automatización activada' : 'Automatización desactivada')} /> }, { key: 'x', label: '', render: (r) => <Menu label={'Acciones de ' + r.name} items={[{ text: 'Editar', run: () => setEdit(r) }, { text: 'Eliminar', danger: true, run: () => setRemove(r) }]} /> }]} />}</Panel>
          <Panel title="Historial" flush><Load q={log}>{(l) => l.length === 0 ? <Empty title="Todavía no se ha ejecutado ninguna" /> : <Table rows={l.slice(0, 50)} caption="Historial" columns={[{ key: 'createdAt', label: 'Fecha', render: (x) => dateTime(x.createdAt) }, { key: 'ruleName', label: 'Automatización', wide: true }, { key: 'detail', label: 'Detalle', wide: true, hide: 'sm' }, { key: 'status', label: 'Resultado', render: (x) => <Badge code={x.status}>{RESULT[x.status]}</Badge> }]} />}</Load></Panel>
          {edit && <Editor d={d} rule={edit === 'new' ? undefined : edit} onClose={() => setEdit(null)} />}
        </div>
      )}</Load>
      {remove && <Confirm title="Eliminar automatización" action="Eliminar" danger onClose={() => setRemove(null)} onConfirm={() => run(() => del('/api/automations/' + remove.id), 'Automatización eliminada')}><p>{remove.name}. También se borrará su historial.</p></Confirm>}
    </>
  )
}

function Editor({ d, rule, onClose }: { d: Data; rule?: Rule; onClose: () => void }) {
  const staff = useStaff()
  const refresh = useRefresh()
  return (
    <Dialog title={rule ? 'Editar automatización' : 'Nueva automatización'} onClose={onClose} size="lg">
      <Form submit="Guardar" onCancel={onClose} initial={rule ? { ...rule } : { active: true, conditions: [], actions: [{ type: 'CREAR_TAREA', title: '', priority: 'MEDIA', dueInDays: 3 }] }}
        fields={[{ name: 'name', label: 'Nombre', required: true }, { name: 'event', label: 'Cuándo', type: 'select', required: true, options: Object.entries(d.events), half: true }, { name: 'ownerId', label: 'Responsable', type: 'staff', half: true, placeholder: 'Quien lleve el asunto' }, { name: 'active', label: 'Activa', type: 'checkbox' }]}
        onSubmit={async (v) => { const b = { ...v, conditions: v.conditions.filter((c: Cond) => c.value.trim()), actions: v.actions.map((a: Act) => ({ ...a, dueInDays: a.dueInDays === '' || a.dueInDays === undefined ? undefined : Number(a.dueInDays), assigneeId: a.assigneeId || undefined })) }; await (rule ? put('/api/automations/' + rule.id, b) : post('/api/automations', b)); toast('Automatización guardada'); refresh(); onClose() }}>
        {(v: Values, set) => {
          const cond = (i: number, o: Partial<Cond>) => set({ conditions: v.conditions.map((c: Cond, j: number) => (j === i ? { ...c, ...o } : c)) })
          const act = (i: number, o: Partial<Act>) => set({ actions: v.actions.map((a: Act, j: number) => (j === i ? { ...a, ...o } : a)) })
          const names: [string, string][] = [['name', 'Nombre'], ...(FIELDS[v.event] ?? [])]
          return (
            <>
              <section className="stack"><h3>Solo si</h3>{v.conditions.length === 0 && <p className="muted">Se ejecuta siempre.</p>}
                {v.conditions.map((c: Cond, i: number) => <div key={i} className="row"><select aria-label="Dato" style={{ width: 'auto' }} value={c.field} onChange={(e) => cond(i, { field: e.target.value })}>{names.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select><select aria-label="Comparación" style={{ width: 'auto' }} value={c.op} onChange={(e) => cond(i, { op: e.target.value })}>{OPS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select><input aria-label="Valor" style={{ flex: 1, width: 'auto' }} value={c.value} onChange={(e) => cond(i, { value: e.target.value })} /><Button small onClick={() => set({ conditions: v.conditions.filter((_: Cond, j: number) => j !== i) })}>Quitar</Button></div>)}
                <div><Button small onClick={() => set({ conditions: [...v.conditions, { field: 'name', op: 'CONTIENE', value: '' }] })}>Añadir condición</Button></div></section>
              <section className="stack"><h3>Entonces</h3>
                {v.actions.map((a: Act, i: number) => (
                  <div key={i} className="proposal" style={{ borderLeftColor: 'var(--blue)' }}>
                    <div className="row between"><select aria-label="Acción" style={{ width: 'auto' }} value={a.type} onChange={(e) => act(i, { type: e.target.value })}>{Object.entries(d.actions).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>{v.actions.length > 1 && <Button small onClick={() => set({ actions: v.actions.filter((_: Act, j: number) => j !== i) })}>Quitar</Button>}</div>
                    {['CREAR_TAREA', 'NOTIFICAR'].includes(a.type) && <><input aria-label="Texto" placeholder="Texto de la tarea o del aviso" value={a.title ?? ''} onChange={(e) => act(i, { title: e.target.value })} /><small className="muted">{'Escriba {{name}} donde quiera el nombre del expediente, cliente o documento.'}</small></>}
                    {a.type === 'CREAR_TAREA' && <div className="grid"><label className="row">Prioridad<select style={{ width: 'auto' }} value={a.priority ?? 'MEDIA'} onChange={(e) => act(i, { priority: e.target.value })}>{options(PRIORITY).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></label><label className="row">Vence a los<input type="number" min={0} style={{ width: 80 }} value={a.dueInDays ?? ''} onChange={(e) => act(i, { dueInDays: e.target.value })} />días</label><label className="row">Para<select style={{ width: 'auto' }} value={a.assigneeId ?? ''} onChange={(e) => act(i, { assigneeId: e.target.value })}><option value="">Quien lleve el asunto</option>{staff.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}</select></label></div>}
                  </div>
                ))}
                <div><Button small onClick={() => set({ actions: [...v.actions, { type: 'NOTIFICAR', title: '' }] })}>Añadir acción</Button></div></section>
            </>
          )
        }}
      </Form>
    </Dialog>
  )
}

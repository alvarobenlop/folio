import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { del, post } from '../lib/api'
import { date, dateTime } from '../lib/format'
import { useAct, useApi, useFilters, useStaff, type Page } from '../lib/hooks'
import { options, ORIGIN, PRIORITY, TASK } from '../lib/labels'
import { useSession } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Due, Empty, Facts, FilterSelect, Filters, Load, PageHead, Pager, Panel, Ref, SearchBox, Table } from '../ui'
import { Form } from '../ui/form'
import { DocumentDialog } from './Documents'
import { NewTask } from './quick'

export type Task = { id: string; title: string; description: string | null; caseId: string | null; caseReference: string | null; caseTitle: string | null; clientName: string | null; assigneeId: string | null; assigneeName: string | null; priority: string; status: string; dueOn: string | null; completedAt: string | null; origin: string; createdByName: string | null; comments: number; collaboratorIds: string[]; documentIds: string[]; version: number; createdAt: string }
const closed = (t: Task) => ['COMPLETADA', 'CANCELADA'].includes(t.status)

export function Tasks() {
  const { values, set, query } = useFilters()
  const board = values.vista === 'tablero'
  const q = useApi<Page<Task>>('/api/tasks' + query({ abrir: '', vista: '', status: values.status ?? 'ABIERTAS', size: board ? 100 : 25 }).replace('status=TODAS&', '').replace(/&?status=TODAS/, ''), { keep: true })
  const staff = useStaff()
  const s = useSession()
  const [create, setCreate] = useState(false)
  const add = <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Nueva tarea</Button>
  return (
    <>
      <PageHead title="Tareas"><Button aria-pressed={board} onClick={() => set({ vista: board ? null : 'tablero' })}>{board ? 'Ver como lista' : 'Ver como tablero'}</Button>{add}</PageHead>
      <Filters>
        <SearchBox placeholder="Buscar tareas" />
        <select aria-label="Estado" value={values.status ?? 'ABIERTAS'} onChange={(e) => set({ status: e.target.value })}><option value="ABIERTAS">Abiertas</option><option value="TODAS">Todas</option>{options(TASK).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
        <FilterSelect name="assigneeId" label="Asignada a" options={[[s.user.id, 'Mí'], ...staff.filter((x) => x.id !== s.user.id).map((x) => [x.id, x.name] as [string, string])]} />
        <FilterSelect name="priority" label="Prioridad" options={options(PRIORITY)} /><FilterSelect name="due" label="Vencimiento" options={[['VENCIDAS', 'Vencidas'], ['HOY', 'Hoy'], ['SEMANA', 'En 7 días']]} />
      </Filters>
      <Load q={q} rows={8}>{(p) => p.items.length === 0 ? <Panel><Empty title="Ninguna tarea con estos filtros" action={add} /></Panel> : board ? <Board rows={p.items} /> : <Panel flush><TaskTable rows={p.items} sort={values.sort} onSort={(x) => set({ sort: x })} /><Pager page={p} onPage={(n) => set({ page: n || null })} /></Panel>}</Load>
      {create && <NewTask onClose={() => setCreate(false)} />}
      {values.abrir && <TaskDialog id={values.abrir} onClose={() => set({ abrir: null, page: values.page })} />}
    </>
  )
}

function Board({ rows }: { rows: Task[] }) {
  const { set, values } = useFilters()
  const { run } = useAct()
  return <div className="board">{options(TASK).slice(0, 5).map(([k, l]) => {
    const mine = rows.filter((t) => t.status === k)
    return <section key={k} aria-label={l} onDragOver={(e) => e.preventDefault()} onDrop={(e) => { const id = e.dataTransfer.getData('text/plain'); if (rows.find((t) => t.id === id)?.status !== k) run(() => post(`/api/tasks/${id}/status`, { status: k }), 'Tarea actualizada') }}>
      <h2>{l} <span className="muted">{mine.length}</span></h2>
      {mine.map((t) => <article key={t.id} draggable onDragStart={(e) => e.dataTransfer.setData('text/plain', t.id)}><button className="link" onClick={() => set({ abrir: t.id, page: values.page })}>{t.title}</button><div className="row between">{t.dueOn ? <Due day={t.dueOn} done={closed(t)} /> : <span />}{t.priority !== 'MEDIA' && <Badge code={t.priority}>{PRIORITY[t.priority]}</Badge>}</div><small className="muted">{t.assigneeName}{t.caseReference && `, ${t.caseReference}`}</small>
        <select aria-label={`Estado de ${t.title}`} value={t.status} onChange={(e) => run(() => post(`/api/tasks/${t.id}/status`, { status: e.target.value }), 'Tarea actualizada')}>{options(TASK).map(([a, b]) => <option key={a} value={a}>{b}</option>)}</select></article>)}
    </section>
  })}</div>
}

export function TaskTable({ rows, inCase, sort, onSort }: { rows: Task[]; inCase?: boolean; sort?: string; onSort?: (s: string) => void }) {
  const [open, setOpen] = useState('')
  const { run } = useAct()
  return (
    <>
      <Table rows={rows} caption="Tareas" sort={sort} onSort={onSort} columns={[
        { key: 'done', label: '', render: (t) => <input type="checkbox" aria-label={`Completar ${t.title}`} checked={t.status === 'COMPLETADA'} disabled={t.status === 'CANCELADA'} onChange={() => run(() => post(`/api/tasks/${t.id}/status`, { status: t.status === 'COMPLETADA' ? 'PENDIENTE' : 'COMPLETADA' }), t.status === 'COMPLETADA' ? 'Tarea reabierta' : 'Tarea completada')} /> },
        { key: 'title', label: 'Tarea', sort: 'title', wide: true, render: (t) => <><button className="link" onClick={() => setOpen(t.id)}>{t.title}</button>{t.comments > 0 && <small>{t.comments === 1 ? '1 comentario' : `${t.comments} comentarios`}</small>}</> },
        ...(inCase ? [] : [{ key: 'case', label: 'Expediente', render: (t: Task) => t.caseId && <Link to={'/expedientes/' + t.caseId}><Ref>{t.caseReference}</Ref></Link> }]),
        { key: 'dueOn', label: 'Vence', sort: 'dueOn', render: (t) => <Due day={t.dueOn} done={closed(t)} /> }, { key: 'priority', label: 'Prioridad', sort: 'priority', hide: 'sm', render: (t) => <Badge code={t.priority}>{PRIORITY[t.priority]}</Badge> },
        { key: 'assigneeName', label: 'Asignada a', sort: 'assigneeName', hide: 'sm' }, { key: 'status', label: 'Estado', sort: 'status', hide: 'sm', render: (t) => <Badge code={t.status}>{TASK[t.status]}</Badge> },
      ]} />
      {open && <TaskDialog id={open} onClose={() => setOpen('')} />}
    </>
  )
}

export function TaskDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const q = useApi<{ task: Task; comments: { id: string; body: string; author: string | null; createdAt: string }[]; documents: { id: string; name: string }[]; history: { at: string; userName: string | null; summary: string; origin: string }[] }>('/api/tasks/' + id)
  const { run } = useAct()
  const staff = useStaff()
  const [mode, setMode] = useState('')
  const [doc, setDoc] = useState('')
  const [n, setN] = useState(0)
  return (
    <Dialog title="Tarea" side onClose={onClose}>
      <Load q={q}>{({ task: t, comments, documents, history }) => (
        <div className="stack wide">
          <div className="row between"><h3 style={{ fontSize: '1.15rem' }}>{t.title}</h3><div className="row"><Button small onClick={() => setMode('edit')}>Editar</Button><Button small onClick={() => setMode('delete')}>Quitar</Button></div></div>
          <label className="row"><span className="lbl">Estado</span><select style={{ width: 'auto' }} value={t.status} onChange={(e) => run(() => post(`/api/tasks/${id}/status`, { status: e.target.value }), 'Tarea actualizada')}>{options(TASK).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></label>
          <Facts items={[['Vence', t.dueOn && <Due day={t.dueOn} done={closed(t)} />], ['Prioridad', PRIORITY[t.priority]], ['Asignada a', t.assigneeName ?? 'Sin asignar'], ['Colaboran', t.collaboratorIds.map((c) => staff.find((s) => s.id === c)?.name).filter(Boolean).join(', ')], ['Expediente', t.caseId && <Link to={'/expedientes/' + t.caseId}>{t.caseReference} {t.caseTitle}</Link>], ['Creada por', t.createdByName ?? ORIGIN[t.origin]], ['Creada', date(t.createdAt)], ['Completada', dateTime(t.completedAt)]]} />
          {t.description && <p className="prose">{t.description}</p>}
          {documents.length > 0 && <section><h3>Documentos</h3><ul>{documents.map((d) => <li key={d.id}><button className="link" onClick={() => setDoc(d.id)}>{d.name}</button></li>)}</ul></section>}
          <section className="stack"><h3>Comentarios</h3>{comments.map((c) => <div key={c.id} className="msg" style={{ maxWidth: 'none' }}><pre>{c.body}</pre><small>{c.author}, {dateTime(c.createdAt)}</small></div>)}
            <Form key={n} fields={[{ name: 'body', label: 'Añadir comentario', type: 'textarea', rows: 2, required: true }]} submit="Comentar" onSubmit={async (v) => { await run(() => post(`/api/tasks/${id}/comments`, v)); setN(n + 1) }} /></section>
          <section><h3>Historial</h3><ul className="items" style={{ marginTop: 8 }}>{history.map((h, i) => <li key={i}><div>{h.summary}<small>{h.userName ?? 'Sistema'}, {dateTime(h.at)}</small></div></li>)}</ul></section>
          {mode === 'edit' && <NewTask task={t} onClose={() => setMode('')} />}
          {mode === 'delete' && <Confirm title="Quitar tarea" action="Enviar a la papelera" danger onClose={() => setMode('')} onConfirm={async () => { onClose(); await run(() => del('/api/tasks/' + id), 'Tarea en la papelera') }}><p>{t.title}</p></Confirm>}
        </div>
      )}</Load>
      {doc && <DocumentDialog id={doc} onClose={() => setDoc('')} />}
    </Dialog>
  )
}

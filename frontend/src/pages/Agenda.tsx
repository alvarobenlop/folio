import { ChevronLeft, ChevronRight, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { del, download } from '../lib/api'
import { addDays, date, dateLong, dateTime, isoDay, time } from '../lib/format'
import { useAct, useApi, useFilters, useStaff } from '../lib/hooks'
import { APPOINTMENT, APPOINTMENT_STATUS } from '../lib/labels'
import { Button, Confirm, Dialog, Facts, Failure, Notice, PageHead, Ref } from '../ui'
import { Picker, type Values } from '../ui/form'
import { NewAppointment } from './quick'
import { TaskDialog } from './Tasks'

type Item = { kind: 'PLAZO' | 'CITA' | 'TAREA'; id: string; title: string; startsAt: string | null; endsAt: string | null; day: string; type: string | null; status: string; detail: string | null; caseId: string | null; caseReference: string | null; userName: string | null; color: string | null }
const DOW = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo']
const monday = (d: string) => addDays(d, -((new Date(d + 'T12:00:00Z').getUTCDay() + 6) % 7))
const month = new Intl.DateTimeFormat('es-ES', { month: 'long', year: 'numeric', timeZone: 'UTC' })

export function Agenda() {
  const { values, set } = useFilters()
  const staff = useStaff()
  const { run } = useAct()
  const view = values.vista ?? (window.innerWidth < 820 ? 'dia' : 'mes')
  const day = values.dia ?? isoDay()
  const first = day.slice(0, 8) + '01'
  const [from, n] = view === 'mes' ? [monday(first), 42] : view === 'semana' ? [monday(day), 7] : [day, 1]
  const days = Array.from({ length: n }, (_, i) => addDays(from, i))
  const path = `from=${from}&to=${days.at(-1)}${values.userId ? '&userId=' + values.userId : ''}${values.caseId ? '&caseId=' + values.caseId : ''}`
  const q = useApi<Item[]>('/api/agenda?' + path, { keep: true })
  const [open, setOpen] = useState<Item | null>(null)
  const [create, setCreate] = useState('')
  const move = (dir: number) => {
    if (view !== 'mes') return set({ dia: addDays(day, dir * n) })
    const d = new Date(first + 'T12:00:00Z')
    d.setUTCMonth(d.getUTCMonth() + dir)
    set({ dia: d.toISOString().slice(0, 10) })
  }
  const today = isoDay()
  const of = (d: string) => (q.data ?? []).filter((e) => e.day === d)
  const event = (e: Item) => <button key={e.kind + e.id} className={`ev ${e.kind === 'PLAZO' ? 'deadline' : e.kind === 'TAREA' ? 'task' : ''} ${['CANCELADA', 'CANCELADO', 'COMPLETADA', 'CUMPLIDO'].includes(e.status) ? 'off' : ''}`} style={e.kind === 'CITA' && e.color ? { ['--c' as string]: e.color } : undefined} onClick={() => setOpen(e)} title={e.title}>{e.kind === 'PLAZO' ? <strong>Plazo: </strong> : e.kind === 'TAREA' ? 'Tarea: ' : e.startsAt && <strong>{time(e.startsAt)} </strong>}{e.title}</button>
  return (
    <>
      <PageHead title="Agenda">
        <Button onClick={() => run(() => download(`/api/agenda.ics?${path}`), 'Calendario descargado')}>Descargar .ics</Button>
        <Button kind="primary" onClick={() => setCreate(day < today ? today : day)}><Plus size={17} aria-hidden />Nueva cita</Button>
      </PageHead>
      <div className="filters">
        <Button onClick={() => move(-1)} aria-label="Anterior" className="icon-only"><ChevronLeft size={18} /></Button><Button onClick={() => set({ dia: null })}>Hoy</Button><Button onClick={() => move(1)} aria-label="Siguiente" className="icon-only"><ChevronRight size={18} /></Button>
        <h2 aria-live="polite" style={{ margin: '0 8px', textTransform: 'none' }}>{view === 'mes' ? month.format(new Date(first + 'T12:00:00Z')) : view === 'dia' ? dateLong(day) : `${date(days[0])} a ${date(days[6])}`}</h2>
        <select aria-label="Vista" value={view} onChange={(e) => set({ vista: e.target.value })}><option value="mes">Mes</option><option value="semana">Semana</option><option value="dia">Día</option></select>
        <select aria-label="Agenda de" value={values.userId ?? ''} onChange={(e) => set({ userId: e.target.value })}><option value="">Todo el despacho</option>{staff.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}</select>
        <div style={{ flex: '1 1 220px', maxWidth: 320 }}><Picker kind="case" value={values.caseId ?? null} onChange={(id) => set({ caseId: id })} placeholder="Todos los expedientes" /></div>
      </div>
      {q.error ? <Failure error={q.error} retry={() => q.refetch()} /> : view === 'mes' ? (
        <div className="month">
          {DOW.map((d) => <div key={d} className="dow">{d.slice(0, 3)}</div>)}
          {days.map((d) => { const l = of(d); return <div key={d} className={`${d.slice(0, 7) !== day.slice(0, 7) ? 'out' : ''} ${d === today ? 'today' : ''}`}><button className="day" aria-label={`${dateLong(d)}, ${l.length} elementos`} onClick={() => set({ vista: 'dia', dia: d })}>{Number(d.slice(8))}</button>{l.slice(0, 3).map((e) => event(e))}{l.length > 3 && <button className="link" style={{ fontSize: '.82rem' }} onClick={() => set({ vista: 'dia', dia: d })}>{l.length - 3} más</button>}</div> })}
        </div>
      ) : (
        <div className="week" style={{ ['--n' as string]: n }}>
          {days.map((d, i) => <div key={d} className={d === today ? 'today' : ''}><h3><span className="day" style={{ borderRadius: 13, minWidth: 26, textAlign: 'center' }}>{Number(d.slice(8))}</span>{n > 1 && DOW[i]}</h3>{of(d).map((e) => event(e))}{of(d).length === 0 && <p className="muted" style={{ fontSize: '.88rem' }}>Sin citas ni plazos</p>}</div>)}
        </div>
      )}
      {create && <NewAppointment day={create} onClose={() => setCreate('')} />}
      {open?.kind === 'TAREA' && <TaskDialog id={open.id} onClose={() => setOpen(null)} />}
      {open?.kind === 'CITA' && <Meeting id={open.id} onClose={() => setOpen(null)} />}
      {open?.kind === 'PLAZO' && <Dialog title={open.title} size="sm" onClose={() => setOpen(null)}><p>Vence el <strong>{date(open.day)}</strong></p>{open.status === 'PROPUESTO' && <Notice tone="amber">Este plazo está sin confirmar.</Notice>}<Facts items={[['Expediente', open.caseReference && <Ref>{open.caseReference}</Ref>], ['Cliente', open.detail], ['Responsable', open.userName]]} /><footer><Link className="btn primary" to={`/expedientes/${open.caseId}/plazos`}>Abrir en el expediente</Link></footer></Dialog>}
    </>
  )
}

function Meeting({ id, onClose }: { id: string; onClose: () => void }) {
  const a = useApi<Values>('/api/appointments/' + id).data
  const [mode, setMode] = useState('')
  const { run } = useAct()
  if (!a) return null
  if (mode === 'edit') return <NewAppointment appointment={a} onClose={onClose} />
  if (mode === 'delete') return <Confirm title="Quitar cita" action="Enviar a la papelera" danger onClose={onClose} onConfirm={() => run(() => del('/api/appointments/' + id), 'Cita en la papelera')}><p>{a.title}</p></Confirm>
  return <Dialog title={a.title} onClose={onClose} size="sm"><Facts items={[['Tipo', APPOINTMENT[a.type]], ['Estado', APPOINTMENT_STATUS[a.status]], ['Empieza', dateTime(a.startsAt)], ['Termina', dateTime(a.endsAt)], ['Lugar', a.location], ['Agenda de', a.userName], ['Expediente', a.caseId && <Link to={'/expedientes/' + a.caseId}>{a.caseReference}</Link>], ['Cliente', a.clientName], ['Portal', a.visibleToClient ? 'La ve el cliente' : 'No la ve el cliente'], ['Notas', a.notes]]} /><footer><Button onClick={() => setMode('delete')}>Quitar</Button><Button kind="primary" onClick={() => setMode('edit')}>Editar</Button></footer></Dialog>
}

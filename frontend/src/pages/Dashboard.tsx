import { Link } from 'react-router'
import { dateLong, dateTime, money, plural, time } from '../lib/format'
import { useApi, useTitle } from '../lib/hooks'
import { ACTIVITY_ALL, PRIORITY } from '../lib/labels'
import { useSession } from '../lib/session'
import { Badge, Due, Empty, Load, Panel, Ref } from '../ui'

type Row = Record<string, any>
type Data = { openCases?: number; recentCases?: Row[]; activity?: Row[]; deadlines?: Row[]; overdueDeadlines?: number; weekDeadlines?: number; unconfirmedDeadlines?: number; tasks?: Row[]; openTasks?: number; today?: Row[]; receivable?: number; overdueAmount?: number; overdueInvoices?: Row[]; pendingNotices?: number; pendingConflicts?: number; leadsToFollow?: number; awaitingReply?: number }

export function Dashboard() {
  const s = useSession()
  useTitle('Inicio')
  const q = useApi<Data>('/api/dashboard')
  return (
    <>
      <header className="page-head"><div><h1>Hola, {s.user.name.split(' ')[0]}</h1><p className="muted">{dateLong(new Date())}</p></div></header>
      <Load q={q} rows={8}>{(d) => {
        const waiting: [number | undefined, string, string, string][] = [
          [d.unconfirmedDeadlines, 'plazo sin confirmar', 'plazos sin confirmar', '/plazos?status=PROPUESTO'], [d.pendingNotices, 'notificación por revisar', 'notificaciones por revisar', '/plazos/notificaciones'], [d.pendingConflicts, 'conflicto por decidir', 'conflictos por decidir', '/clientes/conflictos'],
          [d.awaitingReply, 'mensaje sin responder', 'mensajes sin responder', '/comunicaciones?awaiting=true'], [d.leadsToFollow, 'potencial cliente que contactar', 'potenciales clientes que contactar', '/clientes/potenciales'],
        ]
        const pending = waiting.filter(([n]) => n)
        return (
          <>
            <div className="figures">
              {d.weekDeadlines !== undefined && <Link to="/plazos?status=ACTIVOS"><b>{d.weekDeadlines}</b><span>Plazos en 7 días</span></Link>}
              {!!d.overdueDeadlines && <Link to="/plazos?status=ACTIVOS" className="late"><b>{d.overdueDeadlines}</b><span>Plazos vencidos</span></Link>}
              {d.openTasks !== undefined && <Link to={`/tareas?assigneeId=${s.user.id}&status=ABIERTAS`}><b>{d.openTasks}</b><span>Tareas mías</span></Link>}
              {d.openCases !== undefined && <Link to="/expedientes?category=ABIERTO"><b>{d.openCases}</b><span>Expedientes abiertos</span></Link>}
              {d.receivable !== undefined && <Link to="/facturacion"><b>{money(d.receivable)}</b><span>Pendiente de cobro{d.overdueAmount ? `, ${money(d.overdueAmount)} vencido` : ''}</span></Link>}
            </div>
            <div className="cols main">
              <div className="stack wide">
                {d.deadlines && <Panel title="Próximos plazos" actions={<Link to="/plazos">Ver todos</Link>}>
                  {d.deadlines.length === 0 ? <Empty title="Sin plazos abiertos">Cuando registre un plazo aparecerá aquí por orden de vencimiento.</Empty>
                    : <ul className="items">{d.deadlines.map((x) => <li key={x.id}><div><Link to={`/expedientes/${x.caseId}/plazos`}>{x.title}</Link><small><Ref>{x.caseReference}</Ref> {x.caseTitle}. {x.responsibleName}</small></div><div className="row" style={{ flexWrap: 'nowrap' }}>{x.status === 'PROPUESTO' && <Badge code="PROPUESTO">Sin confirmar</Badge>}<Due day={x.dueOn} /></div></li>)}</ul>}
                </Panel>}
                {d.tasks && <Panel title="Mis tareas" actions={<Link to="/tareas">Ver todas</Link>}>
                  {d.tasks.length === 0 ? <Empty title="No tiene tareas pendientes" /> : <ul className="items">{d.tasks.map((t) => <li key={t.id}><div><Link to={'/tareas?abrir=' + t.id}>{t.title}</Link>{t.caseReference && <small><Ref>{t.caseReference}</Ref></small>}</div><div className="row" style={{ flexWrap: 'nowrap' }}>{['ALTA', 'URGENTE'].includes(t.priority) && <Badge code={t.priority}>{PRIORITY[t.priority]}</Badge>}<Due day={t.dueOn} /></div></li>)}</ul>}
                </Panel>}
                {!!d.recentCases?.length && <Panel title="Expedientes con movimiento"><ul className="items">{d.recentCases.map((c) => <li key={c.id}><div><Link to={'/expedientes/' + c.id}>{c.title}</Link><small>{c.clientName}</small></div><div className="row" style={{ flexWrap: 'nowrap' }}><span className="muted hide-sm">{c.statusName}</span><Ref color={c.areaColor}>{c.reference}</Ref></div></li>)}</ul></Panel>}
              </div>
              <div className="stack wide">
                {pending.length > 0 && <Panel title="Espera su decisión"><ul className="items">{pending.map(([n, one, many, to]) => <li key={to}><Link to={to}>{plural(n!, one, many)}</Link></li>)}</ul></Panel>}
                {d.today && <Panel title="Hoy en su agenda" actions={<Link to="/agenda">Agenda</Link>}>{d.today.length === 0 ? <p className="muted">Sin citas para hoy.</p> : <ul className="items">{d.today.map((a) => <li key={a.id}><div><strong>{time(a.startsAt)}</strong> {a.title}{a.location && <small>{a.location}</small>}</div>{a.caseId && <Link to={'/expedientes/' + a.caseId}><Ref>{a.caseReference}</Ref></Link>}</li>)}</ul>}</Panel>}
                {!!d.overdueInvoices?.length && <Panel title="Facturas vencidas"><ul className="items">{d.overdueInvoices.map((i) => <li key={i.id}><div><Link to={'/facturacion/facturas/' + i.id}>{i.fullNumber}</Link><small>{i.clientName}</small></div><strong>{money(i.pending)}</strong></li>)}</ul></Panel>}
                {!!d.activity?.length && <Panel title="Última actividad"><ul className="items">{d.activity.map((a) => <li key={a.id}><div><Link to={`/expedientes/${a.caseId}/bitacora`}>{a.title}</Link><small>{ACTIVITY_ALL[a.type]}, {a.caseReference}. {a.userName}, {dateTime(a.occurredAt)}</small></div></li>)}</ul></Panel>}
              </div>
            </div>
          </>
        )
      }}</Load>
    </>
  )
}

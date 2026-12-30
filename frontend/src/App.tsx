import { Component, lazy, Suspense, type ReactNode } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router'
import { useAuth, useCan } from './lib/session'
import { Activate, Forgot, Login, VerifyEmail } from './pages/Access'
import { Shell } from './Shell'
import { Empty, Failure, Skeleton } from './ui'

const page = <T extends Record<string, any>>(load: () => Promise<T>, name: keyof T) => lazy(async () => ({ default: (await load())[name] }))
const clients = () => import('./pages/Clients'), cases = () => import('./pages/Cases'), kase = () => import('./pages/CaseDetail'), agenda = () => import('./pages/Agenda'), deadlines = () => import('./pages/Deadlines'), docs = () => import('./pages/Documents'), comms = () => import('./pages/Comms'), billing = () => import('./pages/Billing'), invoices = () => import('./pages/Invoices'), money = () => import('./pages/Money'), ai = () => import('./pages/Assistant'), ai2 = () => import('./pages/AssistantTools'), admin = () => import('./pages/Admin'), data = () => import('./pages/Data'), settings = () => import('./pages/Settings'), portal = () => import('./pages/Portal')
const Dashboard = page(() => import('./pages/Dashboard'), 'Dashboard')
const Clients = page(clients, 'Clients'), Client = page(clients, 'ClientDetail'), Contacts = page(clients, 'Contacts'), Leads = page(clients, 'Leads'), Conflicts = page(clients, 'Conflicts')
const Cases = page(cases, 'Cases'), Case = page(kase, 'CaseDetail')
const Agenda = page(agenda, 'Agenda'), Tasks = page(() => import('./pages/Tasks'), 'Tasks')
const Deadlines = page(deadlines, 'Deadlines'), Notices = page(deadlines, 'Notices'), Rules = page(deadlines, 'Rules')
const Documents = page(docs, 'Documents'), Comms = page(comms, 'Comms')
const Billing = page(billing, 'BillingHome'), Budgets = page(billing, 'Budgets'), Budget = page(billing, 'BudgetDetail'), Letters = page(billing, 'Letters')
const Invoice = page(invoices, 'InvoiceDetail'), Reconcile = page(invoices, 'Reconcile')
const Time = page(money, 'TimePage'), Expenses = page(money, 'Expenses'), Retainers = page(money, 'Retainers'), Fees = page(money, 'Fees')
const Reports = page(() => import('./pages/Reports'), 'Reports')
const Assistant = page(ai, 'Assistant'), Actions = page(ai2, 'Actions'), Drafts = page(ai2, 'Drafts'), Anonymize = page(ai2, 'Anonymize'), AiLog = page(ai2, 'AiLog'), Mcp = page(ai2, 'Mcp')
const Automations = page(() => import('./pages/Automations'), 'Automations')
const Users = page(admin, 'Users'), Roles = page(admin, 'Roles'), AuditLog = page(admin, 'AuditLog'), AccessLog = page(admin, 'AccessLog'), Integrations = page(admin, 'Integrations')
const Imports = page(data, 'Imports'), Exports = page(data, 'Exports'), Trash = page(data, 'Trash')
const Firm = page(settings, 'Firm'), CatalogsPage = page(settings, 'CatalogsPage'), Calendars = page(settings, 'Calendars'), Templates = page(settings, 'Templates'), AiSettings = page(settings, 'AiSettings'), Account = page(settings, 'Account')
const Portal = page(portal, 'Portal')

class Boundary extends Component<{ children: ReactNode; at: string }, { error: Error | null }> {
  state = { error: null as Error | null }
  static getDerivedStateFromError(error: Error) { return { error } }
  componentDidUpdate(p: { at: string }) { if (p.at !== this.props.at && this.state.error) this.setState({ error: null }) }
  render() { return this.state.error ? <Failure error={new Error('Esta pantalla ha fallado. Recargue la página; si se repite, avise a quien administra Folio.')} retry={() => location.reload()} /> : this.props.children }
}

export function App() {
  const { session, loading, error, refresh } = useAuth()
  const can = useCan()
  const { pathname, search } = useLocation()
  if (loading) return <main><Skeleton /></main>
  if (error || !session) return <main><Failure error={error ?? new Error('Sin respuesta')} retry={refresh} /></main>
  const open = (
    <>
      <Route path="/recuperar" element={<Forgot />} />
      <Route path="/activar" element={<Activate />} />
      <Route path="/restablecer" element={<Activate reset />} />
      <Route path="/verificar" element={<VerifyEmail />} />
    </>
  )
  if (!session.authenticated || session.mfaPending) return <Routes>{open}<Route path="*" element={<Login mfa={session.mfaPending} next={pathname + search} />} /></Routes>
  if (session.user.portal) return <Boundary at={pathname}><Suspense fallback={<main><Skeleton /></main>}><Routes>{open}<Route path="/portal/*" element={<Portal />} /><Route path="*" element={<Navigate to="/portal" replace />} /></Routes></Suspense></Boundary>
  const guard = (p: string, el: ReactNode) => (can(p) ? el : <Empty title="No tiene permiso para ver esto">Pida acceso a la persona que administra el despacho.</Empty>)
  return (
    <Shell>
      <Boundary at={pathname}>
        <Suspense fallback={<Skeleton rows={8} />}>
          <Routes>
            {open}
            <Route path="/" element={<Dashboard />} />
            <Route path="/acceso" element={<Navigate to="/" replace />} />
            <Route path="/clientes" element={guard('clients.read', <Clients />)} />
            <Route path="/clientes/contactos" element={guard('clients.read', <Contacts />)} />
            <Route path="/clientes/potenciales" element={guard('leads.manage', <Leads />)} />
            <Route path="/clientes/conflictos" element={guard('conflicts.decide', <Conflicts />)} />
            <Route path="/clientes/:id" element={guard('clients.read', <Client />)} />
            <Route path="/expedientes" element={guard('cases.read', <Cases />)} />
            <Route path="/expedientes/:id/:tab?" element={guard('cases.read', <Case />)} />
            <Route path="/plazos" element={guard('deadlines.read', <Deadlines />)} />
            <Route path="/plazos/notificaciones" element={guard('deadlines.write', <Notices />)} />
            <Route path="/plazos/reglas" element={guard('deadlines.read', <Rules />)} />
            <Route path="/agenda" element={guard('calendar.use', <Agenda />)} />
            <Route path="/tareas" element={guard('tasks.use', <Tasks />)} />
            <Route path="/documentos" element={guard('documents.read', <Documents />)} />
            <Route path="/comunicaciones/:id?" element={guard('communications.use', <Comms />)} />
            <Route path="/facturacion" element={can('billing.read') ? <Billing /> : guard('time.write', <Navigate to="/facturacion/horas" replace />)} />
            <Route path="/facturacion/presupuestos" element={guard('billing.read', <Budgets />)} />
            <Route path="/facturacion/presupuestos/:id" element={guard('billing.read', <Budget />)} />
            <Route path="/facturacion/encargos" element={guard('billing.read', <Letters />)} />
            <Route path="/facturacion/facturas/:id" element={guard('billing.read', <Invoice />)} />
            <Route path="/facturacion/horas" element={guard('time.write', <Time />)} />
            <Route path="/facturacion/gastos" element={guard('billing.read', <Expenses />)} />
            <Route path="/facturacion/provisiones" element={guard('billing.read', <Retainers />)} />
            <Route path="/facturacion/igualas" element={guard('billing.read', <Fees />)} />
            <Route path="/facturacion/conciliacion" element={guard('billing.write', <Reconcile />)} />
            <Route path="/informes/:kind?" element={guard('reports.read', <Reports />)} />
            <Route path="/asistente" element={guard('ai.use', <Assistant />)} />
            <Route path="/asistente/propuestas" element={guard('ai.use', <Actions />)} />
            <Route path="/asistente/borradores" element={guard('ai.use', <Drafts />)} />
            <Route path="/asistente/seudonimizar" element={guard('ai.use', <Anonymize />)} />
            <Route path="/asistente/actividad" element={guard('ai.use', <AiLog />)} />
            <Route path="/asistente/conexiones" element={guard('mcp.use', <Mcp />)} />
            <Route path="/automatizaciones" element={guard('automations.manage', <Automations />)} />
            <Route path="/administracion" element={<Navigate to={can('users.manage') ? '/administracion/usuarios' : can('imports.manage') ? '/administracion/importar' : '/administracion/papelera'} replace />} />
            <Route path="/administracion/usuarios" element={guard('users.manage', <Users />)} />
            <Route path="/administracion/roles" element={guard('users.manage', <Roles />)} />
            <Route path="/administracion/auditoria" element={guard('audit.read', <AuditLog />)} />
            <Route path="/administracion/accesos" element={guard('audit.read', <AccessLog />)} />
            <Route path="/administracion/importar/:id?" element={guard('imports.manage', <Imports />)} />
            <Route path="/administracion/exportar" element={guard('exports.run', <Exports />)} />
            <Route path="/administracion/papelera" element={guard('trash.manage', <Trash />)} />
            <Route path="/configuracion" element={<Navigate to={can('settings.manage') ? '/configuracion/despacho' : '/configuracion/cuenta'} replace />} />
            <Route path="/configuracion/despacho" element={guard('settings.manage', <Firm />)} />
            <Route path="/configuracion/catalogos" element={guard('settings.manage', <CatalogsPage />)} />
            <Route path="/configuracion/festivos" element={guard('settings.manage', <Calendars />)} />
            <Route path="/configuracion/plantillas" element={guard('settings.manage', <Templates />)} />
            <Route path="/configuracion/ia" element={guard('settings.manage', <AiSettings />)} />
            <Route path="/configuracion/integraciones" element={guard('integrations.manage', <Integrations />)} />
            <Route path="/configuracion/cuenta" element={<Account />} />
            <Route path="*" element={<Empty title="Esta página no existe">Revise la dirección o use el menú para volver.</Empty>} />
          </Routes>
        </Suspense>
      </Boundary>
    </Shell>
  )
}

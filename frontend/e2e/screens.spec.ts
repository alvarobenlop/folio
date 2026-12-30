import { AxeBuilder } from '@axe-core/playwright'
import { expect, test } from '@playwright/test'
import { get, login, USERS, watch } from './support'

const FIXED = ['/', '/clientes', '/clientes/contactos', '/clientes/potenciales', '/clientes/conflictos', '/expedientes', '/plazos', '/plazos/notificaciones', '/plazos/reglas', '/agenda', '/tareas', '/documentos', '/comunicaciones', '/facturacion', '/facturacion/presupuestos', '/facturacion/presupuestos/nuevo', '/facturacion/encargos', '/facturacion/horas', '/facturacion/gastos', '/facturacion/provisiones', '/facturacion/igualas', '/facturacion/conciliacion', '/informes', '/informes/economica', '/informes/comercial', '/asistente', '/asistente/propuestas', '/asistente/borradores', '/asistente/seudonimizar', '/asistente/actividad', '/asistente/conexiones', '/automatizaciones', '/administracion/usuarios', '/administracion/roles', '/administracion/auditoria', '/administracion/accesos', '/administracion/importar', '/administracion/exportar', '/administracion/papelera', '/configuracion/despacho', '/configuracion/catalogos', '/configuracion/festivos', '/configuracion/plantillas', '/configuracion/ia', '/configuracion/integraciones', '/configuracion/cuenta']
const CASE_TABS = ['', '/bitacora', '/documentos', '/plazos', '/tareas', '/economia', '/comunicaciones', '/partes', '/ia', '/auditoria']
const PORTAL = ['/portal', '/portal/documentos', '/portal/economia', '/portal/mensajes', '/portal/cuenta']

async function dynamic(page: import('@playwright/test').Page) {
  const first = async (p: string) => (await get<{ items: { id: string }[] }>(page, p)).items[0]?.id
  const c = await first('/api/cases?sort=reference&size=1')
  return [...CASE_TABS.map((t) => `/expedientes/${c}${t}`), `/clientes/${await first('/api/clients?size=1')}`, `/facturacion/facturas/${await first('/api/invoices?size=1&status=EMITIDA')}`, `/facturacion/presupuestos/${await first('/api/budgets?size=1')}`, `/comunicaciones/${await first('/api/threads?size=1')}`]
}

for (const [device, size] of [['escritorio', { width: 1920, height: 1080 }], ['portátil', { width: 1366, height: 768 }], ['tableta', { width: 768, height: 1024 }], ['móvil', { width: 390, height: 844 }]] as const) {
  for (const part of [0, 1, 2]) {
    test(`pantallas del despacho en ${device}, parte ${part + 1}`, async ({ page }) => {
      test.setTimeout(150_000)
      await page.setViewportSize(size)
      await login(page, USERS.admin)
      const routes = [...FIXED, ...(await dynamic(page))].filter((_, i) => i % 3 === part)
      await visit(page, routes, device)
    })
  }
  test(`portal del cliente en ${device}`, async ({ page }) => {
    await page.setViewportSize(size)
    await login(page, USERS.client)
    const cases = (await get<{ cases: { id: string }[] }>(page, '/api/portal/home')).cases
    await visit(page, [...PORTAL, ...cases.slice(0, 1).map((c) => '/portal/expedientes/' + c.id)], device)
  })
}

async function visit(page: import('@playwright/test').Page, routes: string[], device: string) {
  const found: string[] = []
  const problems = watch(page)
  for (const r of routes) {
    problems.length = 0
    await page.goto(r)
    await page.locator('h1').first().waitFor({ timeout: 8000 }).catch(() => found.push(`${r}: sin título`))
    await page.waitForLoadState('networkidle')
    await page.locator('.skeleton').first().waitFor({ state: 'detached', timeout: 5000 }).catch(() => found.push(`${r}: carga sin terminar`))
    const over = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
    if (over > 1) found.push(`${r}: desborda ${over} px`)
    const hidden = await page.evaluate(() => { const a = document.querySelector('.tabs [aria-current=page]')?.getBoundingClientRect(); return a && (a.left < -1 || a.right > innerWidth + 1) })
    if (hidden) found.push(`${r}: la pestaña abierta no se ve`)
    const codes = (await page.locator('body').innerText()).match(/\b[A-Z]{2,}_[A-Z_]{2,}\b/g)?.filter((c) => c !== 'MAIL_MODE')
    if (codes?.length) found.push(`${r}: código interno a la vista: ${codes.join(', ')}`)
    // Las reglas de accesibilidad dependen de los dos diseños, ancho y estrecho; los tamaños intermedios comprueban el ajuste.
    if (device === 'escritorio' || device === 'móvil') {
      const axe = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
      for (const v of axe.violations) found.push(`${r}: ${v.id} (${v.nodes.length}) ${v.nodes[0].target.join(' ')} ${v.nodes[0].failureSummary?.split('\n')[1]?.trim().slice(0, 170) ?? ''}`)
    }
    found.push(...problems.map((p) => `${r}: ${p}`))
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/${({ escritorio: 'd', portátil: 'p', tableta: 't', móvil: 'm' } as Record<string, string>)[device]}${r.replace(/[0-9a-f]{8}-[0-9a-f-]{27}/, 'id').replace(/\//g, '_')}.png` })
  }
  expect(found, found.join('\n')).toEqual([])
}

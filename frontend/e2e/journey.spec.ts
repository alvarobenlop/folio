import { createHmac } from 'node:crypto'
import { mkdirSync, writeFileSync } from 'node:fs'
import { expect, test, type Page } from '@playwright/test'
import { activation, csrf, dialog, get, login, MAILPIT, menu, nif, PASSWORD, pdf, tag, toast, USERS, watch } from './support'

const day = (n: number) => new Intl.DateTimeFormat('sv-SE').format(new Date(Date.now() + n * 864e5))

/** Código de seis cifras como el de una aplicación de autenticación (RFC 6238). */
function totp(secret: string, ahead = 0) {
  const bits = [...secret.replace(/\s/g, '')].map((c) => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0')).join('')
  const key = Buffer.from(bits.match(/.{8}/g)!.map((b) => parseInt(b, 2)))
  const step = Buffer.alloc(8)
  step.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30_000) + ahead))
  const h = createHmac('sha1', key).update(step).digest()
  return String((h.readUInt32BE(h[19] & 15) & 0x7fffffff) % 1_000_000).padStart(6, '0')
}

async function activate(page: Page, link: string, email: string, password: string) {
  const url = new URL(link)
  await page.goto(url.pathname + url.search)
  await page.getByLabel('Contraseña nueva').fill(password)
  await page.getByLabel('Repita la contraseña').fill(password)
  await page.getByRole('button', { name: 'Guardar contraseña' }).click()
  await page.getByRole('button', { name: 'Ir al acceso' }).click()
  await enter(page, email, password)
}
async function enter(page: Page, email: string, password: string) {
  await page.getByLabel('Correo').fill(email)
  await page.getByLabel('Contraseña').fill(password)
  await page.getByRole('button', { name: 'Entrar' }).click()
}

/** Los 27 pasos del encargo, con una abogada, una clienta y unos datos inventados que no existían antes. */
test('Recorrido de 27 pasos, del acceso al historial', async ({ page, browser }) => {
  test.setTimeout(240_000)
  const done: { n: number; name: string; ms: number; note?: string }[] = []
  const step = async (name: string, run: () => Promise<unknown>, shot: Page = page, note?: string) => {
    const n = done.length + 1, t0 = Date.now()
    await test.step(`${n}. ${name}`, run)
    done.push({ n, name, ms: Date.now() - t0, note })
    if (process.env.SHOTS) await shot.screenshot({ path: `${process.env.SHOTS}/recorrido-${String(n).padStart(2, '0')}.png` })
  }
  const t = tag(), email = `elena.${t}@almenara.example`, pass = PASSWORD + 'z', title = `Reclamación por obra ${t}`
  // Apellidos sin parecido entre ejecuciones: con nombres casi iguales, la comprobación de conflictos detiene el alta, como debe.
  const word = () => { const w = tag() + tag(); return w[0].toUpperCase() + w.slice(1) }
  const surname = `${word()} ${word()}`

  // Preparación: administración invita a la abogada, que activa el segundo factor.
  const boss = await (await browser.newContext()).newPage()
  await login(boss, USERS.admin)
  const role = (await get<any[]>(boss, '/api/roles')).find((r) => r.code === 'ABOGADO').id
  const invited = await boss.request.post('/api/users/invite', { headers: await csrf(boss.request), data: { email, fullName: `Elena Prado ${t}`, roleId: role, hourlyRate: 120 } })
  expect(invited.status(), await invited.text()).toBe(200)
  const { link } = await invited.json()
  if (MAILPIT) expect(link, 'con correo real, quien invita no ve el enlace').toBeFalsy()
  await activate(page, await activation(boss, email, async () => link), email, pass)
  await expect(page.getByRole('heading', { name: 'Hola, Elena' })).toBeVisible()
  await page.goto('/configuracion/cuenta')
  await page.getByRole('button', { name: 'Activar', exact: true }).click()
  const secret = (await dialog(page).locator('.token').innerText()).replace(/\s/g, '')
  await dialog(page).getByLabel('Código').fill(totp(secret))
  await dialog(page).getByRole('button', { name: 'Activar' }).click()
  await page.getByRole('button', { name: 'Ya los he guardado' }).click()
  await page.request.post('/api/auth/logout', { headers: await csrf(page.request) })
  const problems = watch(page)

  await step('Inicio de sesión', async () => {
    await page.goto('/')
    await enter(page, email, pass)
    await expect(page.getByRole('heading', { name: 'Verificación en dos pasos' })).toBeVisible()
    // Con la contraseña sola todavía no se ve nada.
    expect((await page.request.get('/api/cases')).status()).toBe(403)
  })
  problems.length = 0
  await step('Segundo factor', async () => {
    await page.getByLabel('Código').fill(totp(secret, 1))
    await page.getByRole('button', { name: 'Entrar' }).click()
    await expect(page.getByRole('heading', { name: 'Hola, Elena' })).toBeVisible()
  })
  await step('Panel de inicio', async () => {
    await expect(page.locator('.skeleton')).toHaveCount(0)
    await expect(page.getByRole('main')).toContainText(/plazo/i)
  })
  let client = ''
  await step('Alta de cliente', async () => {
    await page.getByRole('button', { name: 'Crear' }).click()
    await page.getByRole('menuitem', { name: 'Cliente' }).click()
    await dialog(page).getByLabel('Nombre', { exact: true }).fill('Irene')
    await dialog(page).getByLabel('Apellidos').fill(`${surname}`)
    await dialog(page).getByLabel('NIF, NIE o CIF').fill(nif())
    await dialog(page).getByRole('button', { name: 'Crear cliente' }).click()
    await expect(page.getByRole('heading', { name: `Irene ${surname}` })).toBeVisible()
    client = new URL(page.url()).pathname
  })
  await step('Comprobación de conflictos', async () => {
    await page.getByRole('button', { name: 'Abrir expediente' }).first().click()
    await dialog(page).getByLabel('Asunto').fill(title)
    await dialog(page).getByLabel('Área').selectOption({ label: 'Civil' })
    await dialog(page).getByLabel('NIG').fill('2807900220260' + String(Math.floor(Math.random() * 1e6)).padStart(6, '0'))
    await dialog(page).getByLabel('Nombre de la parte contraria 1').fill('Construcciones Valdemar')
    await dialog(page).getByLabel(/El cliente ve este expediente/).check()
    await dialog(page).getByRole('button', { name: 'Abrir expediente' }).click()
    const c = dialog(page, 'Revisión de conflicto de intereses')
    await expect(c.getByText('Construcciones Valdemar, S.L.').first()).toBeVisible()
    expect((await get(page, '/api/cases?q=' + encodeURIComponent(title))).total).toBe(0)
  })
  let base = '', nig = ''
  await step('Apertura del expediente', async () => {
    const c = dialog(page, 'Revisión de conflicto de intereses')
    await c.getByRole('button', { name: 'No hay conflicto, continuar' }).click()
    await c.getByLabel('Por qué puede aceptarse').fill('Asuntos sin relación. Consentimiento de ambas partes en el archivo.')
    await c.getByRole('button', { name: 'Autorizar' }).click()
    await expect(page.getByRole('heading', { name: title })).toBeVisible()
    base = new URL(page.url()).pathname
    nig = (await get(page, '/api/cases/' + base.split('/')[2])).case.nig
  })
  await step('Partes', async () => {
    await page.goto(base + '/partes')
    await expect(page.getByText('Construcciones Valdemar').first()).toBeVisible()
    await page.getByRole('button', { name: 'Añadir parte' }).first().click()
    await dialog(page).getByLabel('Posición').selectOption('TESTIGO')
    await dialog(page).getByLabel('Nombre o razón social').fill(`Bruno Testigo ${t}`)
    await dialog(page).locator('button[type=submit]').click()
    await expect(page.getByText(`Bruno Testigo ${t}`).first()).toBeVisible()
  })
  await step('Asignación de otro abogado', async () => {
    await page.goto(base)
    await menu(page, 'Más acciones', 'Editar datos')
    await dialog(page).getByRole('group', { name: 'Equipo con acceso' }).getByText(/Diego/).click()
    await dialog(page).getByRole('button', { name: 'Guardar cambios' }).click()
    await toast(page, 'Expediente actualizado')
    await expect(page.locator('main')).toContainText('Diego')
  })
  await step('Subida de una notificación judicial', async () => {
    await page.goto('/plazos/notificaciones')
    await page.getByRole('button', { name: 'Importar notificaciones' }).first().click()
    await dialog(page).getByLabel('Archivos PDF o ZIP').setInputFiles({ name: `sentencia-${t}.pdf`, mimeType: 'application/pdf', buffer: await pdf(page, ['JUZGADO DE PRIMERA INSTANCIA N.º 12 DE MADRID', `NIG: ${nig}`, 'SENTENCIA n.º 88/2026', 'Procedimiento ordinario 412/2026', 'FALLO: Se condena a la demandada a abonar 8.400,00 euros.', 'Contra esta resolución cabe recurso de apelación en el plazo de VEINTE DÍAS.']) })
    await dialog(page).getByRole('button', { name: /Importar y leer/ }).click()
    await expect(page.getByRole('button', { name: `sentencia-${t}.pdf` })).toBeVisible()
  })
  const review = () => dialog(page, 'Revisar notificación')
  await step('Extracción del contenido', async () => {
    await expect(review().getByRole('cell', { name: /8\.400,00/ }).first()).toBeVisible()
    await expect(review().getByText(/VEINTE DÍAS/).first()).toBeVisible()
  }, page, 'Lector por reglas de Folio, en el propio equipo')
  await step('Análisis asistido', async () => {
    await expect(review().getByRole('heading', { name: 'Lo que se ha leído' })).toBeVisible()
    await expect(review().getByText(/Página 1/).first()).toBeVisible()
    await expect(review().getByText(/^Alta$/).first()).toBeVisible()
  }, page, 'Modo local, sin proveedor externo')
  await step('Propuesta de plazo', async () => {
    // Desplazar y pulsar en el mismo instante deja el clic en el visor de PDF del navegador; una persona no puede hacerlo.
    await review().getByLabel('Crear este plazo').first().scrollIntoViewIfNeeded()
    await review().getByLabel('Crear este plazo').first().check()
    const rules = await review().getByLabel('Regla procesal').first().locator('option').allInnerTexts()
    await review().getByLabel('Regla procesal').first().selectOption({ label: rules.find((o) => /apelaci/i.test(o))! })
    await review().getByRole('button', { name: /Calcular/ }).first().click()
    await expect(review().getByText(/Vence el/).first()).toBeVisible()
    await review().getByRole('button', { name: 'Confirmar e incorporar' }).click()
    await expect(page).toHaveURL(new RegExp(base + '/plazos'))
    await expect(page.locator('main').getByText('Sin confirmar', { exact: true }).first()).toBeVisible()
  })
  await step('Confirmación de la fecha por una persona', async () => {
    const [d] = (await get(page, `/api/deadlines?caseId=${base.split('/')[2]}`)).items
    expect(d.status).toBe('PROPUESTO')
    await page.locator('main table').getByRole('button', { name: d.title, exact: true }).click()
    // El detalle enseña cómo se ha llegado a la fecha: sin eso no hay nada que comprobar.
    await expect(dialog(page).getByRole('heading', { name: 'Cómo se ha calculado' })).toBeVisible()
    await expect(dialog(page).getByText(/Se cuentan 20 días hábiles/)).toBeVisible()
    await dialog(page).getByRole('button', { name: 'He comprobado la fecha, confirmar' }).click()
    await toast(page, 'Plazo confirmado')
    expect((await get(page, '/api/deadlines/' + d.id)).status).toBe('CONFIRMADO')
  })
  await page.goto(base)
  await step('Resumen del expediente', async () => {
    await page.goto(base + '/ia')
    await page.getByRole('button', { name: 'Preparar resumen' }).click()
    await expect(page.getByRole('heading', { name: 'Hechos documentados' })).toBeVisible()
  }, page, 'Modo local, sin proveedor externo')
  await step('Tarea', async () => {
    await menu(page, 'Añadir', 'Tarea')
    await dialog(page).getByLabel('Qué hay que hacer').fill(`Reunir fotografías ${t}`)
    await dialog(page).getByLabel('Asignada a').selectOption({ label: 'Diego Rey Montes' })
    await dialog(page).getByLabel('Vence el').fill(day(5))
    await dialog(page).getByRole('button', { name: 'Crear tarea' }).click()
    await page.goto(base + '/tareas')
    await expect(page.getByText(`Reunir fotografías ${t}`)).toBeVisible()
  })
  await step('Actuación en la bitácora', async () => {
    await menu(page, 'Añadir', 'Actuación')
    await dialog(page).getByLabel('Título').fill(`Llamada con la clienta ${t}`)
    await dialog(page).getByRole('button', { name: 'Registrar', exact: true }).click()
    await page.goto(base + '/bitacora')
    await expect(page.getByText(`Llamada con la clienta ${t}`)).toBeVisible()
  })
  await step('Agenda', async () => {
    const [d] = (await get(page, `/api/deadlines?caseId=${base.split('/')[2]}`)).items
    await page.goto('/agenda?vista=mes&dia=' + d.dueOn)
    await expect(page.getByText(d.title).first()).toBeAttached()
  })
  await step('Presupuesto', async () => {
    await page.goto(base + '/economia')
    await page.getByRole('link', { name: 'Nuevo presupuesto' }).click()
    await page.getByLabel('Descripción', { exact: true }).fill('Reclamación extrajudicial')
    await page.getByLabel('Precio').fill('600')
    await page.getByRole('button', { name: 'Guardar presupuesto' }).click()
    await expect(page.getByText('726,00 €').first()).toBeVisible()
  })
  await step('Horas y gastos', async () => {
    await page.goto(base)
    await menu(page, 'Añadir', 'Horas')
    await dialog(page).getByLabel('Horas', { exact: true }).fill('1')
    await dialog(page).getByLabel('Descripción').fill('Estudio de la sentencia')
    await dialog(page).getByRole('button', { name: 'Registrar', exact: true }).click()
    await toast(page, 'Horas registradas')
    await menu(page, 'Añadir', 'Gasto o suplido')
    await dialog(page).getByLabel('Descripción').fill('Burofax')
    await dialog(page).getByLabel('Importe (€)').fill('34.10')
    await dialog(page).getByRole('button', { name: 'Registrar', exact: true }).click()
    await toast(page, 'Registrado')
  })
  await step('Factura de demostración', async () => {
    await page.goto(base + '/economia')
    await page.getByRole('button', { name: 'Preparar factura' }).click()
    await dialog(page).getByRole('button', { name: 'Crear borrador' }).click()
    await page.getByRole('button', { name: 'Emitir factura' }).click()
    await dialog(page).getByRole('button', { name: /Emitir por/ }).click()
    await expect(page.getByRole('heading', { name: /Factura A2026/ })).toBeVisible()
  }, page, 'Factura interna. No se remite a la AEAT ni cumple VeriFactu')
  await step('Cobro', async () => {
    await page.getByRole('button', { name: 'Registrar cobro' }).click()
    await dialog(page).getByRole('button', { name: 'Registrar cobro' }).click()
    await expect(page.getByText('Pagada').first()).toBeVisible()
    await expect(page.getByText(/Pendiente: 0,00/)).toBeVisible()
  }, page, 'Apunte manual, sin pasarela de pago')
  await step('Compartir un documento con la clienta', async () => {
    await page.goto(base + '/documentos')
    await page.getByRole('button', { name: `sentencia-${t}` }).or(page.getByRole('link', { name: `sentencia-${t}` })).first().click()
    await dialog(page).getByRole('button', { name: 'Compartir con el cliente' }).click()
    await dialog(page).getByRole('button', { name: /Compartir/ }).last().click()
    await expect(dialog(page).getByRole('button', { name: 'Dejar de compartir' })).toBeVisible()
  })
  const her = await (await browser.newContext()).newPage()
  await step('Entrada de la clienta en el portal', async () => {
    await page.goto(client)
    await page.getByRole('button', { name: 'Más acciones' }).click()
    await page.getByRole('menuitem', { name: 'Dar acceso al portal' }).click()
    await dialog(page).getByLabel('Correo').fill(`irene.${t}@correo.example`)
    const [r] = await Promise.all([page.waitForResponse('**/api/users/invite'), dialog(page).getByRole('button', { name: 'Enviar invitación' }).click()])
    const shown = (await r.json()).link
    await activate(her, await activation(boss, `irene.${t}@correo.example`, async () => shown), `irene.${t}@correo.example`, PASSWORD + 'y')
    await expect(her).toHaveURL(/\/portal/)
  }, her, MAILPIT ? 'El correo llega por SMTP a un buzón de pruebas' : 'El correo se guarda en la bandeja de pruebas, sin SMTP real')
  await step('Consulta de la información compartida', async () => {
    await expect(her.getByText(title).first()).toBeVisible()
    await her.goto('/portal/documentos')
    await expect(her.getByText(`sentencia-${t}`).first()).toBeVisible()
    await her.goto('/portal/economia')
    await expect(her.getByText(/A2026\/\d+/).first()).toBeVisible()
  }, her)
  await step('Aislamiento de la clienta y de otro despacho', async () => {
    const id = base.split('/')[2]
    for (const p of ['/api/cases', `/api/cases/${id}/activities`, `/api/cases/${id}`, '/api/audit', '/api/clients', '/api/ai/conversations']) expect((await her.request.get(p)).status(), p).toBe(403)
    const home = JSON.stringify([await get(her, '/api/portal/home'), await get(her, '/api/portal/cases/' + id)])
    for (const hidden of ['Llamada con la clienta', 'Reunir fotografías', 'Bruno Testigo', 'Estudio de la sentencia']) expect(home).not.toContain(hidden)
    const other = await (await browser.newContext()).newPage()
    await login(other, USERS.other)
    for (const p of [`/api/cases/${id}`, `/api/clients/${client.split('/')[2]}`, `/api/cases/${id}/activities`]) expect((await other.request.get(p)).status(), p).toBe(404)
    expect(await get(other, '/api/search?q=' + encodeURIComponent(title))).toEqual([])
  }, her)
  await step('Auditoría', async () => {
    await page.goto(base + '/auditoria')
    await expect(page.locator('main table tbody tr').first()).toBeVisible()
    await expect(page.locator('main')).not.toContainText(/[{}]|"antes"|"despues"/)
    const log = await get(boss, '/api/audit?size=100')
    const mine = JSON.stringify(log.items)
    for (const trace of [`Elena Prado ${t}`, title]) expect(mine).toContain(trace)
  })
  await step('Historial completo', async () => {
    await page.goto(base + '/bitacora')
    await expect(page.getByText(`Llamada con la clienta ${t}`)).toBeVisible()
    await expect(page.getByText(/Notificación: /i).first()).toBeVisible()
  })
  expect(done).toHaveLength(27)
  // El aviso de conflicto llega como 409: es el funcionamiento previsto.
  expect(problems.filter((p) => !p.includes('409'))).toEqual([])
  mkdirSync('test-results', { recursive: true })
  writeFileSync('test-results/recorrido.json', JSON.stringify(done, null, 1))
})

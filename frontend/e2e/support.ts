import { readFileSync } from 'node:fs'
import { expect, type APIRequestContext, type Page } from '@playwright/test'

export const PASSWORD = process.env.DEMO_PASSWORD ?? 'Folio-Demo-2026'
export const USERS = { admin: 'marta@almenara.example', lawyer: 'diego@almenara.example', lawyer2: 'lucia@almenara.example', billing: 'raul@almenara.example', trainee: 'nora@almenara.example', client: 'cliente@valdemar.example', client2: 'tomas@correo.example', other: 'ines@levante.example' }

export const STATES = 'e2e/.auth'

/** Usa la sesión abierta en setup.ts. */
export async function login(page: Page, email: string) {
  await page.context().addCookies(JSON.parse(readFileSync(`${STATES}/${email}.json`, 'utf8')).cookies)
}
export async function csrf(r: APIRequestContext) {
  const c = (await r.storageState()).cookies.find((x) => x.name === 'XSRF-TOKEN')
  return { 'X-XSRF-TOKEN': decodeURIComponent(c?.value ?? '') }
}
export async function get<T = any>(page: Page, path: string): Promise<T> {
  const r = await page.request.get(path)
  expect(r.ok(), `${path}: ${r.status()} ${await r.text()}`).toBeTruthy()
  return r.json()
}
/** Elige en un selector con búsqueda. */
export async function pick(scope: Page | ReturnType<Page['locator']>, label: string | RegExp, text: string, option?: string | RegExp) {
  await scope.getByRole('combobox', { name: label }).fill(text)
  await scope.getByRole('option', { name: option ?? text }).first().click()
}
/** Reúne errores de consola, excepciones y respuestas 5xx o 4xx inesperadas. */
export function watch(page: Page) {
  const problems: string[] = []
  page.on('console', (m) => { if (m.type() === 'error' || m.type() === 'warning') problems.push(`consola: ${m.text().slice(0, 260)}`) })
  page.on('pageerror', (e) => problems.push(`excepción: ${e.message}`))
  page.on('response', (r) => { if (r.status() >= 400) problems.push(`${r.status()} ${r.request().method()} ${new URL(r.url()).pathname}${new URL(r.url()).search}`) })
  return problems
}
/** NIF inventado con letra de control correcta. */
export function nif() {
  const n = Math.floor(Math.random() * 9_000_000) + 1_000
  return String(n).padStart(8, '0') + 'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]
}
/** Con MAILPIT_URL, la aplicación envía correo de verdad a ese buzón y no enseña los enlaces en pantalla. Sin ella está en modo demostración. */
export const MAILPIT = process.env.MAILPIT_URL
export async function mail(page: Page, query: string): Promise<string> {
  let id: string | undefined
  await expect.poll(async () => (id = (await (await page.request.get(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(query)}`)).json()).messages[0]?.ID), { message: `correo para ${query}` }).toBeTruthy()
  return (await (await page.request.get(`${MAILPIT}/api/v1/message/${id}`)).json()).Text
}
/** El enlace de activación: del correo recibido o, en modo demostración, el que enseña la aplicación. */
export async function activation(page: Page, email: string, shown: () => Promise<string | null | undefined>) {
  if (!MAILPIT) return (await shown())!
  const link = (await mail(page, `to:"${email}"`)).match(/https?:\/\/\S+/)
  expect(link, 'enlace en el correo').toBeTruthy()
  return link![0]
}
export const tag = () => Math.random().toString(36).slice(2, 7).replace(/\d/g, (d) => 'abcdefghij'[+d])
/** PDF de verdad, con texto, hecho por el propio navegador. */
export async function pdf(page: Page, lines: string[]) {
  const p = await page.context().newPage()
  await p.setContent(`<body style="font:16px serif">${lines.map((l) => `<p>${l}</p>`).join('')}`)
  const b = await p.pdf()
  await p.close()
  return b
}
export const dialog = (page: Page, name?: string | RegExp) => (name ? page.getByRole('dialog', { name }) : page.getByRole('dialog')).last()
export const toast = (page: Page, text: string | RegExp) => expect(page.getByText(text).first()).toBeVisible()
export async function menu(page: Page, button: string | RegExp, item: string) {
  await page.locator('main').getByRole('button', { name: button, exact: typeof button === 'string' }).first().click()
  await page.getByRole('menuitem', { name: item }).click()
}

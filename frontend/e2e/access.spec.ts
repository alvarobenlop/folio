import { mkdirSync } from 'node:fs'
import { AxeBuilder } from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

const SIZES = { d: [1920, 1080], p: [1366, 768], t: [768, 1024], m: [390, 844] } as const

/** Pantallas sin sesión. La del segundo factor se dibuja con la respuesta que da el servidor a mitad de acceso; el flujo real está en journey.spec.ts. */
for (const [device, [width, height]] of Object.entries(SIZES)) {
  test(`acceso, segundo factor y recuperación a ${width}×${height}`, async ({ page }) => {
    await page.setViewportSize({ width, height })
    // Sin sesión solo se pregunta por la sesión: ninguna otra llamada debe salir.
    const calls: string[] = []
    page.on('request', (r) => { const u = new URL(r.url()).pathname; if (u.startsWith('/api/') && u !== '/api/auth/session') calls.push(u) })
    let current = ''
    await page.route('**/api/auth/session', (r) => (current === 'segundo-factor' ? r.fulfill({ json: { authenticated: true, mfaPending: true } }) : r.continue()))
    for (const [name, path, title] of [['acceso', '/', 'Acceda a su despacho'], ['segundo-factor', '/', 'Verificación en dos pasos'], ['recuperar', '/recuperar', 'Recuperar el acceso']] as const) {
      current = name
      await page.goto(path)
      await expect(page.getByRole('heading', { name: title })).toBeVisible()
      expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(1)
      const axe = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
      expect(axe.violations.map((v) => v.id + ' ' + v.nodes[0].target.join(' '))).toEqual([])
      expect(calls).toEqual([])
      if (process.env.SHOTS) { mkdirSync(process.env.SHOTS, { recursive: true }); await page.screenshot({ path: `${process.env.SHOTS}/${device}_${name}.png` }) }
    }
  })
}

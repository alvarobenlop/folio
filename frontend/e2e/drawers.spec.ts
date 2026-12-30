import { expect, test } from '@playwright/test'
import { dialog, get, login, pdf, tag, USERS } from './support'

/** Los paneles laterales compartían clase con el menú: salían en azul oscuro y, por debajo de 1024 px, no se veían. */
for (const [width, height] of [[1920, 1080], [1366, 768], [768, 1024], [390, 844]]) {
  test(`paneles laterales legibles a ${width}×${height}`, async ({ page }) => {
    await page.setViewportSize({ width, height })
    await login(page, USERS.lawyer)
    const check = async (title: string) => {
      const d = dialog(page, title)
      await expect(d).toBeVisible()
      const box = (await d.boundingBox())!
      expect(Math.round(box.x + box.width)).toBe(width)
      expect(box.x).toBeGreaterThanOrEqual(0)
      expect(await d.evaluate((e) => getComputedStyle(e).backgroundColor)).toBe('rgb(255, 255, 255)')
      if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/${width}_panel-${title.toLowerCase().replace(/\W+/g, '-')}.png` })
      await page.keyboard.press('Escape')
      await expect(d).toBeHidden()
    }
    const [task] = (await get(page, '/api/tasks?size=1')).items
    await page.goto('/tareas')
    await page.getByRole('button', { name: task.title }).first().click()
    await check('Tarea')
    await page.goto('/documentos')
    const doc = page.locator('main table button.link').first()
    const name = await doc.innerText()
    await doc.click()
    await check(name)
    await page.goto('/plazos/notificaciones')
    await page.getByRole('button', { name: 'Importar notificaciones' }).first().click()
    await dialog(page).getByLabel('Archivos PDF o ZIP').setInputFiles({ name: `panel-${tag()}.pdf`, mimeType: 'application/pdf', buffer: await pdf(page, ['PROVIDENCIA', 'Se concede un plazo de CINCO DÍAS para alegaciones.', tag()]) })
    await dialog(page).getByRole('button', { name: 'Importar y leer' }).click()
    await expect(dialog(page, 'Revisar notificación').getByLabel('Crear este plazo')).toHaveCount(1)
    await check('Revisar notificación')
  })
}

import { mkdirSync, writeFileSync } from 'node:fs'
import { request } from '@playwright/test'
import { csrf, PASSWORD, STATES, USERS } from './support'

/** Una sesión por usuario para toda la batería: el límite de intentos de acceso sigue activo. */
export default async function setup() {
  mkdirSync(STATES, { recursive: true })
  for (const email of Object.values(USERS)) {
    const r = await request.newContext({ baseURL: process.env.BASE_URL ?? 'http://localhost:8080', ignoreHTTPSErrors: process.env.BASE_URL === 'https://localhost' })
    await r.get('/api/auth/session')
    const res = await r.post('/api/auth/login', { data: { email, password: PASSWORD }, headers: await csrf(r) })
    if (!res.ok()) throw new Error(`No se puede entrar como ${email}: ${await res.text()}`)
    await r.get('/api/auth/session')
    writeFileSync(`${STATES}/${email}.json`, JSON.stringify(await r.storageState()))
    await r.dispose()
  }
}

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, del, post, qs, setExpiredHandler, upload } from './api'

const answer = (status: number, body?: unknown) => new Response(body === undefined ? null : JSON.stringify(body), { status })
const fetcher = vi.fn<typeof fetch>()
beforeEach(() => { vi.stubGlobal('fetch', fetcher); document.cookie = 'XSRF-TOKEN=ficha%2Buno; path=/' })
afterEach(() => { fetcher.mockReset(); setExpiredHandler(() => {}) })
const sent = () => fetcher.mock.calls.at(-1)![1]!

describe('api', () => {
  it('las lecturas no llevan testigo y las escrituras sí, descodificado', async () => {
    fetcher.mockImplementation(async () => answer(200, { ok: true }))
    await api('/api/cases')
    expect(sent().headers).not.toHaveProperty('X-XSRF-TOKEN')
    await post('/api/cases', { title: 'Uno' })
    expect(sent()).toMatchObject({ method: 'POST', body: '{"title":"Uno"}', credentials: 'same-origin', headers: { 'X-XSRF-TOKEN': 'ficha+uno', 'Content-Type': 'application/json' } })
    await del('/api/cases/1')
    expect(sent()).toMatchObject({ method: 'DELETE', headers: { 'X-XSRF-TOKEN': 'ficha+uno' } })
  })
  it('una respuesta vacía no rompe', async () => {
    fetcher.mockResolvedValue(answer(200))
    await expect(api('/api/x')).resolves.toBeUndefined()
  })
  it('convierte el error del servidor con su código y sus campos', async () => {
    fetcher.mockResolvedValue(answer(422, { code: 'NO_VALIDO', message: 'Revise el NIF', fields: { taxId: 'NIF incorrecto' } }))
    await expect(post('/api/clients')).rejects.toMatchObject({ status: 422, code: 'NO_VALIDO', message: 'Revise el NIF', fields: { taxId: 'NIF incorrecto' } })
  })
  it('una página de error que no es JSON da un mensaje entendible', async () => {
    fetcher.mockResolvedValue(new Response('<html>502</html>', { status: 502 }))
    await expect(api('/api/x')).rejects.toMatchObject({ status: 502, message: 'No se ha podido completar la operación.' })
  })
  it('sin red lo dice', async () => {
    fetcher.mockRejectedValue(new TypeError('failed to fetch'))
    await expect(api('/api/x')).rejects.toBeInstanceOf(ApiError)
    await expect(api('/api/x')).rejects.toMatchObject({ code: 'RED' })
  })
  it('avisa de la sesión caducada, salvo en el propio acceso', async () => {
    const expired = vi.fn()
    setExpiredHandler(expired)
    fetcher.mockImplementation(async () => answer(401, { code: 'CREDENCIALES', message: 'No' }))
    await expect(post('/api/auth/login')).rejects.toThrow()
    expect(expired).not.toHaveBeenCalled()
    await expect(api('/api/cases')).rejects.toThrow()
    expect(expired).toHaveBeenCalledOnce()
  })
  it('la subida manda archivos, textos y datos cada uno en su formato', async () => {
    fetcher.mockResolvedValue(answer(200, {}))
    await upload('/api/documents', { file: new File(['x'], 'a.pdf'), meta: { name: 'Demanda' }, nada: null })
    const form = sent().body as FormData
    expect([...form.keys()]).toEqual(['file', 'meta'])
    expect((form.get('meta') as Blob).type).toBe('application/json')
    expect(sent().headers).not.toHaveProperty('Content-Type')
  })
  it('la consulta omite lo vacío y conserva el cero', () => {
    expect(qs({ q: 'a b&c', page: 0, x: '', y: null, z: undefined })).toBe('?q=a+b%26c&page=0')
    expect(qs({})).toBe('')
  })
})

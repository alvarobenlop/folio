import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { vi } from 'vitest'
import { SessionProvider } from '../src/lib/session'
import { Toasts } from '../src/ui/toast'

export type Call = { method: string; path: string; body: any }
type Reply = unknown | ((c: Call) => unknown)

/** Monta la interfaz con un servidor de mentira: cada ruta responde un dato o una función; Response para los errores. */
export function mount(ui: ReactNode, routes: Record<string, Reply> = {}, permissions: string[] = [], url = '/') {
  const calls: Call[] = []
  vi.stubGlobal('fetch', vi.fn(async (path: string, o: RequestInit) => {
    const c = { method: o.method ?? 'GET', path, body: typeof o.body === 'string' ? JSON.parse(o.body) : o.body }
    calls.push(c)
    if (path === '/api/auth/session') return Response.json({ authenticated: true, permissions, user: { id: 'yo', name: 'Marta', email: 'marta@prueba.example', role: 'ADMIN', portal: false }, organization: { regionCode: 'MD' }, organizations: [] })
    const key = [`${c.method} ${path.split('?')[0]}`, path.split('?')[0]].find((k) => k in routes)
    if (!key) return Response.json({ code: 'NO_ENCONTRADO', message: 'Sin respuesta preparada: ' + path }, { status: 404 })
    const r = typeof routes[key] === 'function' ? (routes[key] as (c: Call) => unknown)(c) : routes[key]
    return r instanceof Response ? r : Response.json(r ?? null)
  }))
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return { calls, client, ...render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[url]}><SessionProvider>{ui}<Toasts /></SessionProvider></MemoryRouter></QueryClientProvider>) }
}
export const fail = (status: number, code: string, message: string, fields = {}) => Response.json({ status, code, message, fields }, { status })

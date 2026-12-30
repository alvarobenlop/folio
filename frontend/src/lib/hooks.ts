import { useAuth } from './session'
import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from '../ui/toast'
import { api, qs } from './api'

export type Page<T> = { items: T[]; total: number; page: number; size: number }

export function useApi<T>(path: string | null, o: { keep?: boolean; poll?: number | false } = {}) {
  return useQuery({ queryKey: [path], queryFn: () => api<T>(path!), enabled: !!path, placeholderData: o.keep ? keepPreviousData : undefined, refetchInterval: o.poll || false })
}

/** Ejecuta una acción, avisa del resultado y refresca lo que haya en pantalla. */
export function useAct() {
  const client = useQueryClient()
  const [busy, setBusy] = useState(false)
  const run = useCallback(async <T,>(work: () => Promise<T>, done?: string): Promise<T | undefined> => {
    setBusy(true)
    try {
      const r = await work()
      if (done) toast(done)
      await client.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'session' })
      return r
    } catch (e) {
      toast((e as Error).message, 'error')
      return undefined
    } finally {
      setBusy(false)
    }
  }, [client])
  return { run, busy }
}

export function useRefresh() {
  const client = useQueryClient()
  return useCallback(() => client.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'session' }), [client])
}

/** Filtros guardados en la dirección: se pueden compartir y sobreviven a «atrás». */
export function useFilters() {
  const [params, setParams] = useSearchParams()
  const values = Object.fromEntries(params) as Record<string, string>
  const set = useCallback((o: Record<string, string | number | null | undefined>) => {
    setParams((prev) => {
      const next = new URLSearchParams(prev)
      if (!('page' in o)) next.delete('page')
      for (const [k, v] of Object.entries(o)) if (v === null || v === undefined || v === '') next.delete(k); else next.set(k, String(v))
      return next
    }, { replace: true })
  }, [setParams])
  return { values, set, query: (extra: Record<string, unknown> = {}) => qs({ ...values, ...extra }) }
}

export function useDebounced<T>(value: T, ms = 250) {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return v
}

export function useTitle(title: string) {
  useEffect(() => {
    document.title = title ? `${title} | Folio` : 'Folio'
  }, [title])
}

export function useOutside(active: boolean, close: () => void) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!active) return
    const down = (e: MouseEvent) => { if (!ref.current?.contains(e.target as Node)) close() }
    const key = (e: KeyboardEvent) => { if (e.key === 'Escape') close() }
    document.addEventListener('mousedown', down)
    document.addEventListener('keydown', key)
    return () => { document.removeEventListener('mousedown', down); document.removeEventListener('keydown', key) }
  }, [active, close])
  return ref
}

export type Catalogs = {
  areas: { id: string; name: string; color: string; active: boolean; position: number }[]
  statuses: { id: string; name: string; category: string; active: boolean; position: number }[]
  taxes: { kind: string; name: string; rate: number; isDefault: boolean; legalBasis: string }[]
  regions: { code: string; name: string }[]
}
export const useCatalogs = () => useApi<Catalogs>('/api/catalogs').data
export type Staff = { id: string; name: string; color: string; role: string }
/** El portal del cliente no conoce al personal: ahí ni se pide. */
/** Sin sesión de personal no se pide: ni en el acceso ni en el portal. */
export const useStaff = () => { const u = useAuth().session?.user; return useApi<Staff[]>(u && !u.portal ? '/api/staff' : null).data ?? [] }

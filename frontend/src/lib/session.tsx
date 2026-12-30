import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, use, useEffect, type ReactNode } from 'react'
import { api, setExpiredHandler } from './api'

export type Session = {
  authenticated: boolean
  mfaPending?: boolean
  user: { id: string; name: string; email: string; role: string; portal: boolean }
  permissions: string[]
  mfaEnabled: boolean
  emailVerified: boolean
  phone: string | null
  organization: { id: string; name: string; regionCode: string; defaultIrpf: number; invoiceDueDays: number; documentMaxMb: number; aiProvider: string; aiAnonymize: boolean }
  organizations: { id: string; name: string }[]
}

const Ctx = createContext<{ session?: Session; loading: boolean; error: Error | null; refresh: () => Promise<unknown> }>({ loading: true, error: null, refresh: async () => {} })

export function SessionProvider({ children }: { children: ReactNode }) {
  const client = useQueryClient()
  const q = useQuery({ queryKey: ['session'], queryFn: () => api<Session>('/api/auth/session'), staleTime: Infinity, retry: 1 })
  useEffect(() => setExpiredHandler(() => client.setQueryData(['session'], { authenticated: false })), [client])
  return <Ctx value={{ session: q.data, loading: q.isPending, error: q.error, refresh: () => { client.removeQueries({ predicate: (x) => x.queryKey[0] !== 'session' }); return q.refetch() } }}>{children}</Ctx>
}

export const useAuth = () => use(Ctx)
export function useSession() {
  return use(Ctx).session!
}
export function useCan() {
  const s = use(Ctx).session
  return (p: string) => !!s?.permissions?.includes(p)
}

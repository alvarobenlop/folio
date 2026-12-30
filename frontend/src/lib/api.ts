export class ApiError extends Error {
  constructor(readonly status: number, readonly code: string, message: string, readonly fields: Record<string, string> = {}) {
    super(message)
  }
}

type Options = { method?: string; body?: unknown; form?: FormData }

const cookie = (name: string) => document.cookie.split('; ').find((c) => c.startsWith(name + '='))?.slice(name.length + 1)

let onExpired = () => {}
export const setExpiredHandler = (f: () => void) => { onExpired = f }

async function request(path: string, o: Options = {}): Promise<Response> {
  const method = o.method ?? (o.body !== undefined || o.form ? 'POST' : 'GET')
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = decodeURIComponent(cookie('XSRF-TOKEN') ?? '')
  if (o.body !== undefined) headers['Content-Type'] = 'application/json'
  let res: Response
  try {
    res = await fetch(path, { method, headers, body: o.form ?? (o.body !== undefined ? JSON.stringify(o.body) : undefined), credentials: 'same-origin' })
  } catch {
    throw new ApiError(0, 'RED', 'No hay conexión con el servidor. Compruebe su red y vuelva a intentarlo.')
  }
  if (res.ok) return res
  const err = await res.json().catch(() => null)
  if (res.status === 401 && !path.startsWith('/api/auth/')) onExpired()
  throw new ApiError(res.status, err?.code ?? 'ERROR', err?.message ?? 'No se ha podido completar la operación.', err?.fields ?? {})
}

export async function api<T = unknown>(path: string, o?: Options): Promise<T> {
  const res = await request(path, o)
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export const post = <T = unknown>(path: string, body: unknown = {}) => api<T>(path, { method: 'POST', body })
export const put = <T = unknown>(path: string, body: unknown = {}) => api<T>(path, { method: 'PUT', body })
export const del = <T = unknown>(path: string) => api<T>(path, { method: 'DELETE' })
export const upload = <T = unknown>(path: string, parts: Record<string, Blob | Blob[] | string | object | null | undefined>) => {
  const form = new FormData()
  for (const [k, v] of Object.entries(parts)) {
    if (v == null || v === '') continue
    if (Array.isArray(v)) v.forEach((f) => form.append(k, f as Blob))
    else if (v instanceof Blob || typeof v === 'string') form.append(k, v)
    else form.append(k, new Blob([JSON.stringify(v)], { type: 'application/json' }))
  }
  return api<T>(path, { method: 'POST', form })
}

/** Cadena de consulta sin valores vacíos. */
export const qs = (o: Record<string, unknown>) => {
  const p = new URLSearchParams()
  for (const [k, v] of Object.entries(o)) if (v !== undefined && v !== null && v !== '') p.set(k, String(v))
  const s = p.toString()
  return s ? '?' + s : ''
}

/** Descarga con el nombre que da el servidor. */
export async function download(path: string) {
  const res = await request(path)
  const cd = res.headers.get('Content-Disposition') ?? ''
  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(cd)?.[1]
  const name = encoded ? decodeURIComponent(encoded) : (/filename="?([^";]+)"?/i.exec(cd)?.[1] ?? 'descarga')
  const url = URL.createObjectURL(await res.blob())
  const a = Object.assign(document.createElement('a'), { href: url, download: name })
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 10_000)
}

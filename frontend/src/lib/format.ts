const TZ = 'Europe/Madrid'
const f = (o: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat('es-ES', { timeZone: TZ, ...o })
const short = f({ day: '2-digit', month: '2-digit', year: 'numeric' })
const long = f({ weekday: 'long', day: 'numeric', month: 'long' })
const dt = f({ day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' })
const tm = f({ hour: '2-digit', minute: '2-digit' })
const eur = new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR', useGrouping: 'always' } as Intl.NumberFormatOptions)
const num = new Intl.NumberFormat('es-ES', { maximumFractionDigits: 2 })
const iso = new Intl.DateTimeFormat('sv-SE', { timeZone: TZ })

/** Las fechas sin hora se interpretan a mediodía para que ningún huso las mueva de día. */
const at = (s: string | Date) => (s instanceof Date ? s : new Date(s.length === 10 ? s + 'T12:00:00Z' : s))
type D = string | Date | null | undefined

export const date = (s: D) => (s ? short.format(at(s)) : '')
export const dateLong = (s: D) => (s ? long.format(at(s)) : '')
export const dateTime = (s: D) => (s ? dt.format(at(s)) : '')
export const time = (s: D) => (s ? tm.format(at(s)) : '')
export const money = (n: number | string | null | undefined) => eur.format(Number(n ?? 0))
export const number = (n: number | string | null | undefined) => num.format(Number(n ?? 0))
export const isoDay = (d: Date = new Date()) => iso.format(d)
export const addDays = (day: string, n: number) => {
  const d = at(day)
  d.setUTCDate(d.getUTCDate() + n)
  return d.toISOString().slice(0, 10)
}
export const daysTo = (day: string) => Math.round((at(day).getTime() - at(isoDay()).getTime()) / 86_400_000)
export const hours = (min: number | null | undefined) => {
  const m = Number(min ?? 0)
  return `${Math.floor(m / 60)} h${m % 60 ? ` ${m % 60} min` : ''}`
}
export const bytes = (n: number) => (n < 1024 * 1024 ? `${Math.max(1, Math.round(n / 1024))} KB` : `${num.format(n / 1024 / 1024)} MB`)
export const relative = (day: string) => {
  const n = daysTo(day)
  return n === 0 ? 'Hoy' : n === 1 ? 'Mañana' : n === -1 ? 'Ayer' : n > 0 ? `En ${n} días` : `Hace ${-n} días`
}
/** Valor de un campo datetime-local en hora de Madrid, y su vuelta a UTC. */
export const toLocalInput = (s: string) => {
  const p = Object.fromEntries(new Intl.DateTimeFormat('en-GB', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(s)).map((x) => [x.type, x.value]))
  return `${p.year}-${p.month}-${p.day}T${p.hour}:${p.minute}`
}
export const fromLocalInput = (v: string) => {
  const guess = new Date(v + ':00Z')
  const shown = new Date(toLocalInput(guess.toISOString()) + ':00Z')
  return new Date(guess.getTime() - (shown.getTime() - guess.getTime())).toISOString()
}
export const plural = (n: number, one: string, many: string) => `${n.toLocaleString('es-ES')} ${n === 1 ? one : many}`
export const sentence = (s: string | null | undefined) => (s ? s.charAt(0).toUpperCase() + s.slice(1).toLowerCase().replaceAll('_', ' ') : '')

/** Oscurece un color elegido por el despacho hasta que se lea sobre blanco (contraste 4,5 a 1). */
export function ink(hex: string) {
  const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16))
  const lum = () => { const [r, g, b] = c.map((v) => { const x = v / 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4 }); return 0.2126 * r + 0.7152 * g + 0.0722 * b }
  while (1.05 / (lum() + 0.05) < 4.6) for (let i = 0; i < 3; i++) c[i] = Math.floor(c[i] * 0.94)
  return '#' + c.map((v) => v.toString(16).padStart(2, '0')).join('')
}

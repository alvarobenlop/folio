import { describe, expect, it, vi } from 'vitest'
import { addDays, bytes, date, dateTime, fromLocalInput, hours, ink, isoDay, money, relative, toLocalInput } from './format'

describe('fechas en hora de Madrid', () => {
  it('una fecha sin hora no cambia de día en ningún huso', () => {
    expect(date('2026-01-01')).toBe('01/01/2026')
    expect(date('2026-12-31')).toBe('31/12/2026')
    expect(date(null)).toBe('')
  })
  it('una hora UTC se muestra en Madrid, también al cambiar de día', () => {
    expect(dateTime('2026-07-31T22:30:00Z')).toBe('01/08/2026, 00:30')
    expect(isoDay(new Date('2026-12-31T23:30:00Z'))).toBe('2027-01-01')
  })
  it('el campo de fecha y hora va y vuelve en invierno, en verano y junto al cambio de hora', () => {
    for (const [local, utc] of [['2026-01-15T09:00', '2026-01-15T08:00:00.000Z'], ['2026-07-15T09:00', '2026-07-15T07:00:00.000Z'], ['2026-03-29T10:00', '2026-03-29T08:00:00.000Z'], ['2026-10-25T10:00', '2026-10-25T09:00:00.000Z']]) {
      expect(fromLocalInput(local)).toBe(utc)
      expect(toLocalInput(utc)).toBe(local)
    }
  })
  it('suma días y describe la distancia', () => {
    vi.useFakeTimers({ now: new Date('2026-12-28T10:00:00Z') })
    expect(addDays('2026-12-28', 5)).toBe('2027-01-02')
    expect([relative('2026-12-28'), relative('2026-12-29'), relative('2026-12-27'), relative('2027-01-07'), relative('2026-12-20')]).toEqual(['Hoy', 'Mañana', 'Ayer', 'En 10 días', 'Hace 8 días'])
    vi.useRealTimers()
  })
})

describe('cantidades', () => {
  it('escribe euros y horas como en España', () => {
    expect(money(1234.5).replace(/\s/g, ' ')).toBe('1.234,50 €')
    expect(money(null).replace(/\s/g, ' ')).toBe('0,00 €')
    expect([hours(90), hours(120), hours(null)]).toEqual(['1 h 30 min', '2 h', '0 h'])
    expect([bytes(10), bytes(2048), bytes(3 * 1024 * 1024)]).toEqual(['1 KB', '2 KB', '3 MB'])
  })
  it('oscurece cualquier color hasta que se lee sobre blanco', () => {
    const lum = (h: string) => { const [r, g, b] = [1, 3, 5].map((i) => { const x = parseInt(h.slice(i, i + 2), 16) / 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4 }); return 0.2126 * r + 0.7152 * g + 0.0722 * b }
    for (const c of ['#ffff00', '#ffffff', '#33cc99', '#000000']) expect(1.05 / (lum(ink(c)) + 0.05)).toBeGreaterThanOrEqual(4.5)
  })
})

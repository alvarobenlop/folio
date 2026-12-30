import { X } from 'lucide-react'
import { money, number } from '../lib/format'
import { useCatalogs } from '../lib/hooks'
import { LINE, options } from '../lib/labels'
import { Button } from '../ui'

export type Line = { kind: string; description: string; quantity: number | string; unitPrice: number | string; discountPct: number | string; vatRate: number | string }
const cents = (n: number) => Math.round((n + Number.EPSILON) * 100) / 100
const base = (l: Line) => cents(Number(l.quantity || 0) * Number(l.unitPrice || 0) * (1 - Number(l.discountPct || 0) / 100))

/** Vista previa del total. El importe definitivo lo calcula siempre el servidor. */
export function totals(lines: Line[], irpf: number) {
  const taxed = lines.filter((l) => l.kind !== 'SUPLIDO')
  const subtotal = cents(taxed.reduce((a, l) => a + base(l), 0))
  const groups = new Map<number, number>()
  taxed.forEach((l) => groups.set(Number(l.vatRate || 0), (groups.get(Number(l.vatRate || 0)) ?? 0) + base(l)))
  const vat = cents([...groups].reduce((a, [r, b]) => a + cents((b * r) / 100), 0))
  const held = cents((subtotal * irpf) / 100)
  const disbursements = cents(lines.filter((l) => l.kind === 'SUPLIDO').reduce((a, l) => a + base(l), 0))
  return { subtotal, vat, irpf: held, disbursements, total: cents(subtotal + vat - held + disbursements) }
}
export const blankLine = (): Line => ({ kind: 'HONORARIOS', description: '', quantity: 1, unitPrice: '', discountPct: 0, vatRate: 21 })
export const cleanLines = (l: Line[]) => l.map((x) => ({ kind: x.kind, description: x.description, quantity: Number(x.quantity || 0), unitPrice: Number(x.unitPrice || 0), discountPct: Number(x.discountPct || 0), vatRate: x.kind === 'SUPLIDO' ? 0 : Number(x.vatRate) }))

export function LineEditor({ lines, onChange, irpf }: { lines: Line[]; onChange: (l: Line[]) => void; irpf: number }) {
  const rates = useCatalogs()?.taxes.filter((t) => t.kind === 'IVA') ?? []
  const set = (i: number, o: Partial<Line>) => onChange(lines.map((l, j) => (j === i ? { ...l, ...o } : l)))
  const t = totals(lines, irpf)
  return (
    <div className="lines">
      <span className="lbl">Conceptos</span>
      <div className="line head" aria-hidden><span>Tipo</span><span>Descripción</span><span>Cantidad</span><span>Precio</span><span>Dto. %</span><span>IVA</span><span style={{ textAlign: 'right' }}>Importe</span><span /></div>
      {lines.map((l, i) => (
        <div className="line" key={i} role="group" aria-label={`Concepto ${i + 1}`}>
          <select aria-label="Tipo" value={l.kind} onChange={(e) => set(i, { kind: e.target.value })}>{options(LINE).map(([k, x]) => <option key={k} value={k}>{x}</option>)}</select>
          <input aria-label="Descripción" value={l.description} onChange={(e) => set(i, { description: e.target.value })} />
          <input aria-label="Cantidad" type="number" min="0" step="0.01" value={l.quantity} onChange={(e) => set(i, { quantity: e.target.value })} />
          <input aria-label="Precio" type="number" step="0.01" value={l.unitPrice} onChange={(e) => set(i, { unitPrice: e.target.value })} />
          <input aria-label="Descuento en porcentaje" type="number" min="0" max="100" step="0.01" value={l.discountPct} onChange={(e) => set(i, { discountPct: e.target.value })} />
          <select aria-label="IVA" disabled={l.kind === 'SUPLIDO'} value={l.kind === 'SUPLIDO' ? '' : String(Number(l.vatRate))} onChange={(e) => set(i, { vatRate: e.target.value })}>{l.kind === 'SUPLIDO' && <option value="">Sin IVA</option>}{rates.map((r) => <option key={r.name} value={String(Number(r.rate))}>{number(r.rate)} %</option>)}</select>
          <output>{money(base(l))}</output>
          <button type="button" className="icon" aria-label={`Quitar concepto ${i + 1}`} disabled={lines.length === 1} onClick={() => onChange(lines.filter((_, j) => j !== i))}><X size={16} /></button>
        </div>
      ))}
      <div className="row between" style={{ alignItems: 'flex-start' }}><Button small onClick={() => onChange([...lines, blankLine()])}>Añadir concepto</Button><TotalsView t={{ ...t, irpfRate: irpf }} /></div>
    </div>
  )
}

export const TotalsView = ({ t }: { t: { subtotal: number; vat: number; irpf: number; irpfRate: number; disbursements: number; total: number } }) => (
  <table style={{ width: 'auto', minWidth: 270 }}><tbody>
    <tr><td>Base imponible</td><td className="num">{money(t.subtotal)}</td></tr><tr><td>IVA</td><td className="num">{money(t.vat)}</td></tr>
    {t.irpf !== 0 && <tr><td>Retención IRPF ({number(t.irpfRate)} %)</td><td className="num">{money(-t.irpf)}</td></tr>}{t.disbursements !== 0 && <tr><td>Suplidos</td><td className="num">{money(t.disbursements)}</td></tr>}
    <tr><td><strong>Total</strong></td><td className="num"><strong>{money(t.total)}</strong></td></tr>
  </tbody></table>
)

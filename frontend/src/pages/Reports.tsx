import { useNavigate, useParams } from 'react-router'
import { download } from '../lib/api'
import { hours, isoDay, money, number } from '../lib/format'
import { useAct, useApi, useFilters } from '../lib/hooks'
import { useCan } from '../lib/session'
import { Button, Load, PageHead, Panel, Tabs } from '../ui'

type Section = { key: string; title: string; note: string | null; headers: string[]; rows: (string | number | null)[][]; money: number[]; numeric: number[] }
type Report = { title: string; figures: { key: string; label: string; value: number | string; unit: string | null }[]; sections: Section[] }
const MONTH = new Intl.DateTimeFormat('es-ES', { month: 'long', year: 'numeric', timeZone: 'UTC' })
const cell = (v: string | number | null) => (/^\d{4}-\d{2}$/.test(String(v)) ? MONTH.format(new Date(v + '-15T12:00:00Z')) : String(v ?? ''))
const amount = (s: Section, i: number, v: number) => (s.money.includes(i) ? money(v) : number(v))

/** Tabla con una barra por fila en la medida principal: el dato exacto y su magnitud, juntos. */
function Measure({ s }: { s: Section }) {
  const main = s.money[0] ?? s.numeric[0]
  const max = Math.max(0, ...s.rows.map((r) => Number(r[main])))
  return (
    <Panel title={s.title} flush>
      {s.note && <p className="muted" style={{ padding: '10px 18px 0' }}>{s.note.charAt(0).toUpperCase() + s.note.slice(1)}.</p>}
      {s.rows.length === 0 ? <p className="muted" style={{ padding: 18 }}>Sin datos en este periodo.</p> : (
        <div className="table-wrap" tabIndex={0} role="region" aria-label={s.title}><table>
          <thead><tr>{s.headers.map((h, i) => <th key={h} className={s.numeric.includes(i) ? 'num' : ''}>{h}</th>)}<th className="hide-sm" style={{ width: '26%' }}>{s.headers[main]}<span className="sr">, comparación</span></th></tr></thead>
          <tbody>{s.rows.map((r, i) => <tr key={i}>{r.map((v, j) => <td key={j} className={s.numeric.includes(j) ? 'num' : ''}>{s.numeric.includes(j) ? (v === null ? '–' : amount(s, j, Number(v))) : cell(v)}</td>)}<td className="meter hide-sm" title={`${cell(r[0])}: ${amount(s, main, Number(r[main]))}`}>{max > 0 && Number(r[main]) > 0 && <i style={{ width: `${(Number(r[main]) / max) * 100}%` }} />}</td></tr>)}</tbody>
        </table></div>
      )}
    </Panel>
  )
}

export function Reports() {
  const can = useCan()
  const { kind = 'juridica' } = useParams()
  const { values, set } = useFilters()
  const { run } = useAct()
  const go = useNavigate()
  const today = isoDay()
  const from = values.from ?? today.slice(0, 4) + '-01-01'
  const to = values.to ?? today
  const q = useApi<Report>(`/api/reports/${kind}?from=${from}&to=${to}`, { keep: true })
  const quarter = `${today.slice(0, 5)}${String(Math.floor((Number(today.slice(5, 7)) - 1) / 3) * 3 + 1).padStart(2, '0')}-01`
  const file = (f: string) => run(() => download(`/api/reports/${kind}/export?from=${from}&to=${to}&format=${f}`), 'Informe descargado')
  return (
    <>
      <PageHead title="Informes"><Button onClick={() => file('pdf')}>Descargar PDF</Button><Button onClick={() => file('csv')}>Descargar CSV</Button></PageHead>
      <Tabs label="Informes" items={[['/informes', 'Actividad jurídica'], ...(can('reports.economic') ? [['/informes/economica', 'Económico'], ['/informes/comercial', 'Comercial']] as [string, string][] : [])]} />
      <div className="filters">
        <label className="inline">Desde<input type="date" value={from} max={to} onChange={(e) => e.target.value && set({ from: e.target.value })} /></label><label className="inline">Hasta<input type="date" value={to} min={from} onChange={(e) => e.target.value && set({ to: e.target.value })} /></label>
        <Button small onClick={() => set({ from: today.slice(0, 8) + '01', to: today })}>Este mes</Button><Button small onClick={() => set({ from: quarter, to: today })}>Este trimestre</Button><Button small onClick={() => go(`/informes/${kind}`)}>Este año</Button>
      </div>
      <Load q={q} rows={8}>{(r) => <>
        <div className="figures">{r.figures.map((f) => <div key={f.key}><b>{f.unit === 'EUR' ? money(f.value) : f.unit === 'min' ? hours(Number(f.value)) : `${number(f.value)}${f.unit ? ` ${f.unit}` : ''}`}</b><span>{f.label}</span></div>)}</div>
        <div className="stack wide">{r.sections.map((s) => <Measure key={s.key} s={s} />)}</div>
      </>}</Load>
    </>
  )
}

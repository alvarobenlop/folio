import { useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { download, post, upload } from '../lib/api'
import { dateTime } from '../lib/format'
import { useAct, useApi, useFilters } from '../lib/hooks'
import { sentence } from '../lib/labels'
import { Badge, Button, Confirm, Empty, Load, Menu, Notice, PageHead, Pager, Panel, Table } from '../ui'
import { Form, FormModal } from '../ui/form'
import { toast } from '../ui/toast'
import { AdminTabs } from './Admin'

const ENTITIES: [string, string][] = [['CLIENTES', 'Clientes'], ['CONTACTOS', 'Contactos'], ['EXPEDIENTES', 'Expedientes']]
const JOB: Record<string, string> = { SUBIDO: 'Falta relacionar columnas', VALIDADO: 'Lista para confirmar', IMPORTADO: 'Importada', REVERTIDO: 'Deshecha' }
type Job = { id: string; entity: string; fileName: string; headers: string[]; mapping: Record<string, string>; status: string; total: number; valid: number; invalid: number; duplicates: number; imported: number; createdByName: string | null; createdAt: string }
type Jobs = { items: Job[]; fields: Record<string, { key: string; label: string; required: boolean }[]>; maxRows: number }

export function Imports() {
  const { id } = useParams()
  const q = useApi<Jobs>('/api/imports')
  const go = useNavigate()
  const { run } = useAct()
  if (id) return <Load q={q}>{(d) => <ImportJob id={id} fields={d.fields} />}</Load>
  return (
    <>
      <PageHead title="Importar datos" note="Nada se guarda hasta que revise el resultado y confirme. Después puede deshacerse." />
      <AdminTabs />
      <Load q={q}>{(d) => (
        <div className="cols main">
          <Panel title="Importaciones" flush>{d.items.length === 0 ? <Empty title="Todavía no se ha importado nada" /> : <Table rows={d.items} caption="Importaciones" columns={[{ key: 'fileName', label: 'Archivo', wide: true, render: (j) => <><button className="link" onClick={() => go('/administracion/importar/' + j.id)}>{j.fileName}</button><small>{sentence(j.entity)}, {j.total} filas</small></> }, { key: 'createdAt', label: 'Fecha', hide: 'sm', render: (j) => <>{dateTime(j.createdAt)}<small>{j.createdByName}</small></> }, { key: 'imported', label: 'Importadas', num: true }, { key: 'status', label: 'Situación', render: (j) => <Badge code={j.status}>{JOB[j.status]}</Badge> }]} />}</Panel>
          <Panel title="Nueva importación">
            <Form initial={{ entity: 'CLIENTES' }} fields={[{ name: 'entity', label: 'Qué contiene', type: 'select', required: true, options: ENTITIES }, { name: 'file', label: 'Archivo CSV o Excel', type: 'file', required: true, accept: '.csv,.xlsx', hint: `Hasta ${d.maxRows.toLocaleString('es-ES')} filas, con los nombres de columna en la primera.` }]} submit="Subir y revisar" onSubmit={async (v) => { const r = await upload<{ id: string }>('/api/imports', { file: v.file, entity: v.entity }); go('/administracion/importar/' + r.id) }} />
            <h3 style={{ margin: '18px 0 8px' }}>Plantillas</h3><div className="row">{ENTITIES.map(([k, l]) => <Button key={k} small onClick={() => run(() => download('/api/imports/template?entity=' + k))}>{l}</Button>)}</div>
          </Panel>
        </div>
      )}</Load>
    </>
  )
}

type Row = { rowNo: number; data: Record<string, string>; errors: string[]; duplicate: boolean }
function ImportJob({ id, fields }: { id: string; fields: Jobs['fields'] }) {
  const [filter, setFilter] = useState('')
  const q = useApi<{ job: Job; rows: Row[] }>(`/api/imports/${id}${filter ? '?filter=' + filter : ''}`, { keep: true })
  const [map, setMap] = useState<Record<string, string> | null>(null)
  const [mode, setMode] = useState('')
  const { run, busy } = useAct()
  return (
    <Load q={q}>{({ job: j, rows }) => {
      const m = map ?? j.mapping ?? {}
      const editable = ['SUBIDO', 'VALIDADO'].includes(j.status)
      return (
        <>
          <PageHead title={j.fileName} back={['/administracion/importar', 'Importaciones']} note={<>{sentence(j.entity)}, {j.total} filas <Badge code={j.status}>{JOB[j.status]}</Badge></>}>
            {j.status === 'VALIDADO' && !map && <Button kind="primary" disabled={j.valid === 0} onClick={() => setMode('confirm')}>Importar {j.valid} filas</Button>}
            {j.status !== 'SUBIDO' && <Button onClick={() => run(() => download(`/api/imports/${id}/report`))}>Descargar resultado</Button>}
            {j.status === 'IMPORTADO' && <Button onClick={() => setMode('revert')}>Deshacer importación</Button>}
          </PageHead>
          <div className="stack wide">
            {editable && <Panel title="Relacionar columnas" actions={<Button kind={j.status === 'SUBIDO' || map ? 'primary' : 'plain'} busy={busy} onClick={async () => { const ok = await run(async () => { await post(`/api/imports/${id}/validate`, Object.fromEntries(Object.entries(m).filter(([, v]) => v))); return true }, 'Filas comprobadas'); if (ok) setMap(null) }}>Comprobar filas</Button>}>
              <div className="grid">{fields[j.entity].map((f) => <div key={f.key} className="field half"><label htmlFor={'m-' + f.key}>{f.label}{f.required ? '' : <em> (opcional)</em>}</label><select id={'m-' + f.key} value={m[f.key] ?? ''} onChange={(e) => setMap({ ...m, [f.key]: e.target.value })}><option value="">No importar</option>{j.headers.map((h) => <option key={h}>{h}</option>)}</select></div>)}</div>
            </Panel>}
            {j.status !== 'SUBIDO' && <div className="figures"><div><b>{j.valid}</b><span>Válidas</span></div><div><b>{j.duplicates}</b><span>Duplicadas, no se importan</span></div><div className={j.invalid ? 'late' : ''}><b>{j.invalid}</b><span>Con errores</span></div><div><b>{j.imported}</b><span>Importadas</span></div></div>}
            <Panel title="Filas" flush actions={j.status !== 'SUBIDO' && <select aria-label="Filtrar filas" style={{ width: 'auto' }} value={filter} onChange={(e) => setFilter(e.target.value)}><option value="">Todas</option><option value="validas">Válidas</option><option value="duplicados">Duplicadas</option><option value="errores">Con errores</option></select>}>
              {rows.length === 0 ? <Empty title="Ninguna fila" /> : <Table rows={rows.map((r) => ({ ...r, id: String(r.rowNo) }))} caption="Filas" columns={[{ key: 'rowNo', label: 'Fila', num: true }, ...(j.status !== 'SUBIDO' ? [{ key: 'state', label: 'Resultado', wide: true, render: (r: Row) => (r.errors.length ? <span className="error">{r.errors.join('. ')}</span> : r.duplicate ? <Badge tone="amber">Ya existe</Badge> : <Badge tone="green">Válida</Badge>) }] : []), ...j.headers.map((h) => ({ key: 'c-' + h, label: h, render: (r: Row) => r.data[h] }))]} />}
              {j.total > 100 && <p className="muted" style={{ padding: '0 18px 14px' }}>Se muestran las 100 primeras. El resultado completo está en la descarga.</p>}
            </Panel>
          </div>
          {mode === 'confirm' && <Confirm title="Confirmar importación" action={`Importar ${j.valid} filas`} onClose={() => setMode('')} onConfirm={() => run(() => post(`/api/imports/${id}/confirm`), 'Importación terminada')}><p>Se crearán {j.valid} registros. Se omiten {j.duplicates} duplicados y {j.invalid} filas con errores.</p></Confirm>}
          {mode === 'revert' && <Confirm title="Deshacer importación" action="Deshacer" danger onClose={() => setMode('')} onConfirm={() => run(async () => { const r = await post<{ removed: number; kept: number }>(`/api/imports/${id}/revert`); toast(`${r.removed} registros retirados${r.kept ? `, ${r.kept} se conservan porque ya se han usado` : ''}`) })}><p>Se retirarán los registros creados. Los que ya se hayan usado se conservan.</p></Confirm>}
        </>
      )
    }}</Load>
  )
}

const EXPORTS: Record<string, string> = { clientes: 'Clientes', contactos: 'Contactos', expedientes: 'Expedientes', partes: 'Partes', bitacora: 'Bitácora', plazos: 'Plazos', tareas: 'Tareas', citas: 'Citas', presupuestos: 'Presupuestos', facturas: 'Facturas', lineas: 'Conceptos de factura', cobros: 'Cobros', horas: 'Horas', gastos: 'Gastos y suplidos', mensajes: 'Comunicaciones', documentos: 'Listado de documentos' }
export function Exports() {
  const q = useApi<string[]>('/api/exports')
  const { run, busy } = useAct()
  return (
    <>
      <PageHead title="Exportar datos" note="Cada exportación queda anotada en la auditoría." />
      <AdminTabs />
      <div className="stack wide">
        <Panel title="Copia completa"><p style={{ marginBottom: 12 }}>Un ZIP con todas las tablas en CSV, sus relaciones y los documentos originales. Para exportar solo un cliente, hágalo desde su ficha.</p><Button kind="primary" busy={busy} onClick={() => run(() => download('/api/exports/full'), 'Exportación completa descargada')}>Descargar todo</Button></Panel>
        <Panel title="Por tabla" flush><Load q={q}>{(l) => <Table rows={l.map((k) => ({ id: k }))} caption="Tablas" columns={[{ key: 'id', label: 'Datos', render: (r) => EXPORTS[r.id] ?? sentence(r.id) }, { key: 'x', label: '', num: true, render: (r) => <Button small onClick={() => run(() => download('/api/exports/' + r.id), 'Descargado')}>Descargar CSV</Button> }]} />}</Load></Panel>
      </div>
    </>
  )
}

type Item = { type: string; id: string; name: string; detail: string | null; deletedAt: string; deletedByName: string | null }
const KIND: Record<string, string> = { CLIENTE: 'Cliente', EXPEDIENTE: 'Expediente', DOCUMENTO: 'Documento', CONTACTO: 'Contacto', POTENCIAL: 'Potencial cliente', TAREA: 'Tarea', PLAZO: 'Plazo', CITA: 'Cita', ACTUACION: 'Actuación', PRESUPUESTO: 'Presupuesto', GASTO: 'Gasto', HORAS: 'Horas' }
export function Trash() {
  const { values, set } = useFilters()
  const q = useApi<{ items: Item[]; canPurge: boolean }>('/api/trash' + (values.type ? '?type=' + values.type : ''))
  const { run } = useAct()
  const [purge, setPurge] = useState<Item | null>(null)
  const page = Number(values.page ?? 0)
  return (
    <>
      <PageHead title="Papelera" note="Lo eliminado se conserva aquí hasta que alguien autorizado lo borre definitivamente." />
      <AdminTabs />
      <div className="filters"><select aria-label="Tipo" value={values.type ?? ''} onChange={(e) => set({ type: e.target.value })}><option value="">Todo</option>{Object.entries(KIND).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
      <Panel flush><Load q={q}>{(d) => d.items.length === 0 ? <Empty title="La papelera está vacía" /> : <><Table rows={d.items.slice(page * 25, page * 25 + 25)} caption="Papelera" columns={[{ key: 'name', label: 'Elemento', wide: true, render: (x) => <>{x.name}<small>{x.detail}</small></> }, { key: 'type', label: 'Tipo', render: (x) => KIND[x.type] ?? sentence(x.type) }, { key: 'deletedAt', label: 'Eliminado', hide: 'sm', render: (x) => <>{dateTime(x.deletedAt)}<small>{x.deletedByName}</small></> }, { key: 'x', label: '', render: (x) => <div className="row" style={{ flexWrap: 'nowrap', justifyContent: 'flex-end' }}><Button small onClick={() => run(() => post(`/api/trash/${x.type}/${x.id}/restore`), 'Recuperado')}>Recuperar</Button>{d.canPurge && <Menu label={'Más acciones de ' + x.name} items={[{ text: 'Eliminar definitivamente', danger: true, run: () => setPurge(x) }]} />}</div> }]} /><Pager page={{ items: [], total: d.items.length, page, size: 25 }} onPage={(n) => set({ page: n || null })} /></>}</Load></Panel>
      {purge && <FormModal title="Eliminar definitivamente" size="sm" intro={<><Notice tone="red">No se puede deshacer. También se borran los archivos y datos que dependen de este elemento.</Notice><p>Escriba <strong>{purge.name}</strong> para confirmar.</p></>} fields={[{ name: 'confirmation', label: 'Confirmación', required: true }]} submit="Eliminar definitivamente" done="Eliminado definitivamente" onClose={() => setPurge(null)} onSubmit={(v) => post(`/api/trash/${purge.type}/${purge.id}/purge`, v)} />}
    </>
  )
}

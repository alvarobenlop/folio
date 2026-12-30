import { Plus } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { del, download, post, put, upload } from '../lib/api'
import { bytes, date, dateTime } from '../lib/format'
import { useAct, useApi, useFilters, type Page } from '../lib/hooks'
import { DOC, DOC_SOURCE, options, PROVIDER, TEXT_STATUS, VISIBILITY, readAs } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Confirm, Dialog, Empty, Facts, FilterSelect, Filters, List, Load, Menu, Notice, PageHead, Panel, Ref, SearchBox, Skeleton } from '../ui'
import { FormModal, type Values } from '../ui/form'
import { DeadlineForm, Findings, type Reading } from './Deadlines'
import { Preview } from './Preview'
import { docFields, NewDocument, NewTask } from './quick'

export type DocRow = { id: string; name: string; category: string; tags: string[]; visibility: string; status: string; source: string; clientId: string | null; clientName: string | null; caseId: string | null; caseReference: string | null; currentVersion: number; mime: string; sizeBytes: number; textStatus: string; createdAt: string; createdByName: string | null; snippet: string | null }

/** El servidor marca las coincidencias con « »; se resaltan sin interpretar HTML. */
const Snippet = ({ text }: { text: string }) => <small>{text.split(/(«[^»]*»)/).map((p, i) => (p.startsWith('«') ? <mark key={i}>{p.slice(1, -1)}</mark> : p))}</small>

export function Documents() {
  const { values, set, query } = useFilters()
  const q = useApi<Page<DocRow>>('/api/documents' + query({ abrir: '' }), { keep: true })
  const can = useCan()
  const [create, setCreate] = useState(false)
  const add = can('documents.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Subir documentos</Button>
  return (
    <>
      <PageHead title="Documentos">{add}</PageHead>
      <Filters><SearchBox placeholder="Nombre o texto del documento" /><FilterSelect name="category" label="Tipo" options={options(DOC)} /><FilterSelect name="visibility" label="Quién lo ve" options={options(VISIBILITY)} /><FilterSelect name="status" label="Situación" options={[['ACTIVO', 'En uso'], ['ARCHIVADO', 'Archivados']]} />{values.tag && <Button small onClick={() => set({ tag: null })}>Etiqueta «{values.tag}», quitar</Button>}</Filters>
      <Panel flush><List q={q} caption="Documentos" empty={<Empty title="Sin documentos" action={add} />} columns={[
        { key: 'name', label: 'Documento', sort: 'name', wide: true, render: (d) => <><button className="link" onClick={() => set({ abrir: d.id, page: values.page })}>{d.name}</button>{d.snippet ? <Snippet text={d.snippet} /> : d.tags.length > 0 && <small>{d.tags.map((t) => <button key={t} className="link" style={{ marginRight: 8 }} onClick={() => set({ tag: t })}>{t}</button>)}</small>}</> },
        { key: 'category', label: 'Tipo', sort: 'category', hide: 'sm', render: (d) => DOC[d.category] }, { key: 'case', label: 'Expediente', render: (d) => (d.caseId ? <Link to={`/expedientes/${d.caseId}/documentos`}><Ref>{d.caseReference}</Ref></Link> : d.clientName) },
        { key: 'visibility', label: 'Quién lo ve', hide: 'sm', render: (d) => <Badge code={d.visibility}>{VISIBILITY[d.visibility]}</Badge> }, { key: 'sizeBytes', label: 'Tamaño', sort: 'sizeBytes', num: true, hide: 'md', render: (d) => bytes(d.sizeBytes) }, { key: 'createdAt', label: 'Añadido', sort: 'createdAt', hide: 'sm', render: (d) => <>{date(d.createdAt)}<small>{d.createdByName}</small></> },
      ]} /></Panel>
      {create && <NewDocument onClose={() => setCreate(false)} />}
      {values.abrir && <DocumentDialog id={values.abrir} onClose={() => set({ abrir: null, page: values.page })} />}
    </>
  )
}

type Version = { id: string; versionNo: number; fileName: string; mime: string; sizeBytes: number; scanStatus: string; textStatus: string; textMethod: string | null; pageCount: number | null; ocrConfidence: number | null; textError: string | null; createdAt: string; createdByName: string | null }
type Full = { document: Values & { id: string; name: string }; versions: Version[]; allowedUserIds: string[] }
type Analysis = { reading: Reading; provider: string }

export function DocumentDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const [reading, setReading] = useState(true)
  const q = useApi<Full>('/api/documents/' + id, { poll: reading ? 2500 : false })
  const can = useCan()
  const { run, busy } = useAct()
  const [tab, setTab] = useState('ver')
  const [mode, setMode] = useState('')
  const [analysis, setAnalysis] = useState<Analysis>()
  const pages = useApi<{ page: number; text: string }[]>(tab === 'texto' ? `/api/documents/${id}/text` : null)
  const status = q.data?.versions.find((v) => v.versionNo === q.data!.document.currentVersion)?.textStatus
  useEffect(() => { if (status) setReading(status === 'PENDIENTE' || status === 'PROCESANDO') }, [status])
  const analyse = async () => { setTab('ia'); const r = await run(() => post<Analysis>(`/api/ai/documents/${id}/analysis`)); if (r) setAnalysis(r) }
  const get = async (version?: number) => { const r = await run(() => post<{ url: string }>(`/api/documents/${id}/link`, { versionNo: version ?? null, inline: false })); if (r) run(() => download(r.url)) }
  return (
    <Dialog title={q.data?.document.name ?? 'Documento'} side onClose={onClose}>
      <Load q={q}>{({ document: d, versions, allowedUserIds }) => {
        const v = versions.find((x) => x.versionNo === d.currentVersion)!
        const label = d.caseId ? `${d.caseReference} ${d.caseTitle}` : undefined
        const shared = d.visibility === 'COMPARTIDO'
        return (
          <div className="stack">
            <div className="row between">
              <div className="row"><Badge code={d.visibility}>{VISIBILITY[d.visibility]}</Badge>{d.status === 'ARCHIVADO' && <Badge>Archivado</Badge>}{d.caseId && <Link to={'/expedientes/' + d.caseId}><Ref>{d.caseReference}</Ref></Link>}</div>
              <div className="row"><Button small onClick={() => get()}>Descargar</Button>
                {can('documents.share') && d.clientId && <Button small onClick={() => setMode('share')}>{shared ? 'Dejar de compartir' : 'Compartir con el cliente'}</Button>}
                <Menu label="Más acciones" items={[can('documents.write') && { text: 'Editar datos', run: () => setMode('edit') }, can('documents.write') && { text: 'Subir nueva versión', run: () => setMode('version') }, can('documents.write') && { text: d.status === 'ARCHIVADO' ? 'Sacar del archivo' : 'Archivar', run: () => run(() => post(`/api/documents/${id}/archive`, { value: d.status !== 'ARCHIVADO' }), d.status === 'ARCHIVADO' ? 'Documento en uso' : 'Documento archivado') }, can('documents.delete') && { text: 'Enviar a la papelera', danger: true, run: () => setMode('delete') }]} /></div>
            </div>
            <div className="tabs" role="tablist" style={{ margin: 0 }}>{[['ver', 'Vista previa'], ['texto', 'Texto'], ...(can('ai.use') ? [['ia', 'Lectura con IA']] : []), ['datos', 'Datos y versiones']].map(([k, l]) => <a key={k} role="tab" href={'#' + k} aria-selected={tab === k} className={tab === k ? 'active' : ''} onClick={(e) => { e.preventDefault(); if (k === 'ia' && !analysis) analyse(); else setTab(k) }}>{l}</a>)}</div>
            {tab === 'ver' && <Preview id={id} mime={v.mime} version={v.versionNo} />}
            {tab === 'texto' && <>
              {v.textMethod === 'OCR' && <Notice tone="amber">Texto reconocido de una imagen{v.ocrConfidence ? ` con un ${Math.round(v.ocrConfidence)} % de confianza` : ''}. Compárelo con el original, que se conserva sin cambios.</Notice>}
              {v.textStatus !== 'COMPLETADO' ? <p className="muted">{TEXT_STATUS[v.textStatus]}{v.textError ? `. ${v.textError}` : ''}</p> : <Load q={pages}>{(l) => <>{l.map((p) => <section key={p.page}><h3>Página {p.page}</h3><p className="prose">{p.text}</p></section>)}</>}</Load>}
            </>}
            {tab === 'ia' && (busy && !analysis ? <Skeleton rows={6} /> : analysis ? <Reader a={analysis} caseId={d.caseId} label={label} again={analyse} busy={busy} /> : <Empty title="No se ha podido leer" action={<Button onClick={analyse}>Reintentar</Button>} />)}
            {tab === 'datos' && <>
              <Facts items={[['Tipo', DOC[d.category]], ['Origen', DOC_SOURCE[d.source] ?? d.source], ['Cliente', d.clientId && <Link to={'/clientes/' + d.clientId}>{d.clientName}</Link>], ['Etiquetas', d.tags.join(', ')], ['Compartido', dateTime(d.sharedAt)], ['Añadido', `${dateTime(d.createdAt)}${d.createdByName ? `, ${d.createdByName}` : ''}`]]} />
              <h3>Versiones</h3>
              <ul className="items">{versions.map((x) => <li key={x.id}><div>Versión {x.versionNo}: {x.fileName}<small>{bytes(x.sizeBytes)}, {dateTime(x.createdAt)}, {x.createdByName}. {TEXT_STATUS[x.textStatus]}. {x.scanStatus === 'LIMPIO' ? 'Analizado contra virus' : 'Sin análisis antivirus configurado'}</small></div><Button small onClick={() => get(x.versionNo)}>Descargar</Button></li>)}</ul>
            </>}
            {mode === 'edit' && <FormModal title="Editar documento" initial={{ ...d, allowedUserIds }} fields={[{ name: 'name', label: 'Nombre', required: true }, ...docFields(can), { name: 'caseId', label: 'Expediente', type: 'case', initialLabel: label }]} submit="Guardar cambios" done="Documento actualizado" onClose={() => setMode('')} onSubmit={(x) => put('/api/documents/' + id, x)} />}
            {mode === 'version' && <FormModal title="Subir nueva versión" size="sm" fields={[{ name: 'file', label: 'Archivo', type: 'file', required: true }]} submit="Subir" done="Nueva versión guardada" onClose={() => setMode('')} onSubmit={(x) => upload(`/api/documents/${id}/versions`, { file: x.file })} />}
            {mode === 'share' && <Confirm title={shared ? 'Dejar de compartir' : 'Compartir con el cliente'} action={shared ? 'Dejar de compartir' : 'Compartir'} onClose={() => setMode('')} onConfirm={() => run(() => post(`/api/documents/${id}/share`, { value: !shared }), shared ? 'El cliente ya no lo ve' : 'Documento compartido con el cliente')}><p>{shared ? `${d.clientName} dejará de verlo en su portal.` : `${d.clientName} podrá verlo y descargarlo en su portal, y recibirá un aviso.`}</p></Confirm>}
            {mode === 'delete' && <Confirm title="Enviar a la papelera" action="Enviar a la papelera" danger onClose={() => setMode('')} onConfirm={async () => { onClose(); await run(() => del('/api/documents/' + id), 'Documento en la papelera') }}><p>{d.name}</p></Confirm>}
          </div>
        )
      }}</Load>
    </Dialog>
  )
}

function Reader({ a, caseId, label, again, busy }: { a: Analysis; caseId?: string; label?: string; again: () => void; busy: boolean }) {
  const [deadline, setDeadline] = useState(false)
  const [task, setTask] = useState('')
  const can = useCan()
  const r = a.reading
  return (
    <div className="stack">
      <Notice tone="amber">Lectura automática ({PROVIDER[a.provider] ?? a.provider}). Compruebe cada dato con el documento antes de usarlo.</Notice>
      <div className="row between"><h3>{readAs(r.documentType)}</h3><Button small busy={busy} onClick={again}>Volver a leer</Button></div>
      <p className="prose">{r.summary}</p>
      <Findings r={r} />
      {r.deadlines.length > 0 && <section className="stack"><h3>Menciones a plazos</h3>{r.deadlines.map((d, i) => <div key={i} className="proposal"><strong>{d.title}</strong><q>{d.quote}</q><small className="muted">Página {d.page}</small></div>)}{caseId && can('deadlines.write') && <div><Button onClick={() => setDeadline(true)}>Calcular un plazo</Button></div>}</section>}
      {r.obligations.length > 0 && <section><h3>Obligaciones</h3><ul style={{ paddingLeft: 18, listStyle: 'disc' }}>{r.obligations.map((o, i) => <li key={i}>{o}</li>)}</ul></section>}
      {r.tasks.length > 0 && <section><h3>Tareas sugeridas</h3><ul className="items" style={{ marginTop: 8 }}>{r.tasks.map((t, i) => <li key={i}><div>{t}</div><Button small onClick={() => setTask(t)}>Crear tarea</Button></li>)}</ul></section>}
      {deadline && <DeadlineForm caseId={caseId} caseLabel={label} onClose={() => setDeadline(false)} />}
      {task && <NewTask caseId={caseId} caseLabel={label} preset={task} onClose={() => setTask('')} />}
    </div>
  )
}

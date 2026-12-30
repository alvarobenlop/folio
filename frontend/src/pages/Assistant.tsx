import { useQueryClient } from '@tanstack/react-query'
import { Send } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { del, post } from '../lib/api'
import { date } from '../lib/format'
import { useAct, useApi, useFilters } from '../lib/hooks'
import { AI_ACTION, PROVIDER } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Notice, PageHead, Ref, Tabs } from '../ui'
import { Picker, type Values } from '../ui/form'
import { DocumentDialog } from './Documents'

export type Action = { id: string; tool: string; title: string; summary: string; status: string; result: string | null; origin: string; expiresAt: string; createdAt: string }
type Source = { n: number; documentId: string; documentName: string; caseId: string | null; caseReference: string | null; page: number; quote: string }
type Msg = { id: string; role: 'USUARIO' | 'ASISTENTE'; content: string; sources?: Source[] | null; actions?: Action[]; note?: string }
type Answer = { conversationId: string; text: string; sources: Source[]; actions: Action[]; provider: string; model: string | null; anonymized: boolean; replaced: number }

export function AiTabs() {
  const can = useCan()
  const pending = useApi<Action[]>('/api/ai/actions').data?.length
  return <Tabs label="Asistente" items={[['/asistente', 'Conversación'], ['/asistente/propuestas', 'Propuestas', pending], ['/asistente/borradores', 'Borradores'], ['/asistente/seudonimizar', 'Seudonimizar'], ['/asistente/actividad', 'Actividad'], ...(can('mcp.use') ? [['/asistente/conexiones', 'Conexiones MCP'] as [string, string]] : [])]} />
}

/** La IA propone; solo una persona ejecuta. */
export function Proposal({ a, onDone }: { a: Action; onDone?: (a: Action) => void }) {
  const { run, busy } = useAct()
  const [now, setNow] = useState(a)
  useEffect(() => setNow(a), [a])
  const act = async (what: 'confirm' | 'reject') => {
    const r = await run(() => post<Action | undefined>(`/api/ai/actions/${a.id}/${what}`), what === 'confirm' ? 'Hecho' : 'Propuesta rechazada')
    const next = r?.status ? r : { ...now, status: what === 'confirm' ? 'EJECUTADA' : 'RECHAZADA' }
    if (r !== undefined || what === 'reject') { setNow(next); onDone?.(next) }
  }
  return (
    <div className="proposal">
      <div className="row between"><strong>{now.title}</strong>{now.status !== 'PENDIENTE' && <Badge code={now.status}>{AI_ACTION[now.status]}</Badge>}</div>
      <pre>{now.summary}</pre>
      {now.result && <p className="muted">{now.result}</p>}
      {now.status === 'PENDIENTE' && <div className="row"><Button small kind="primary" busy={busy} onClick={() => act('confirm')}>Confirmar</Button><Button small disabled={busy} onClick={() => act('reject')}>Rechazar</Button><small className="muted">Nada cambia hasta que confirme.</small></div>}
    </div>
  )
}

const EXAMPLES = ['¿Qué plazos vencen esta semana?', '¿Qué facturas están sin cobrar?', '¿En qué estado está este expediente?', 'Crea una tarea para revisar la demanda el viernes']

export function Assistant() {
  const { values, set } = useFilters()
  const client = useQueryClient()
  const status = useApi<{ provider: string; anonymize: boolean; generative: boolean }>('/api/ai/status')
  const list = useApi<{ id: string; title: string; caseId: string | null; caseReference: string | null; createdAt: string }[]>('/api/ai/conversations')
  const saved = useApi<Msg[]>(values.c ? '/api/ai/conversations/' + values.c : null)
  const kase = useApi<{ case: Values }>(values.caseId ? '/api/cases/' + values.caseId : null)
  const { run } = useAct()
  const [msgs, setMsgs] = useState<Msg[]>([])
  const [text, setText] = useState('')
  const [busy, setBusy] = useState(false)
  const [doc, setDoc] = useState('')
  // En pantallas estrechas se ve la conversación o la lista, no ambas.
  const [browse, setBrowse] = useState(false)
  const mine = useRef<string | undefined>(undefined)
  const end = useRef<HTMLDivElement>(null)
  useEffect(() => { if (!values.c) { mine.current = undefined; setMsgs([]) } else if (values.c !== mine.current && saved.data) { mine.current = values.c; setMsgs(saved.data) } }, [values.c, saved.data])
  useEffect(() => { end.current?.scrollIntoView({ block: 'end' }) }, [msgs, busy])
  const ask = async (message: string) => {
    if (!message.trim() || busy) return
    setMsgs((m) => [...m, { id: crypto.randomUUID(), role: 'USUARIO', content: message }])
    setText('')
    setBusy(true)
    try {
      const a = await post<Answer>('/api/ai/ask', { conversationId: values.c ?? null, caseId: values.caseId ?? null, message })
      mine.current = a.conversationId
      setMsgs((m) => [...m, { id: crypto.randomUUID(), role: 'ASISTENTE', content: a.text, sources: a.sources, actions: a.actions, note: a.anonymized && a.replaced ? `${a.replaced} datos personales se sustituyeron antes de consultar al modelo.` : undefined }])
      if (!values.c) set({ c: a.conversationId })
      client.invalidateQueries({ queryKey: ['/api/ai/conversations'] })
      client.invalidateQueries({ queryKey: ['/api/ai/actions'] })
    } catch (e) {
      setMsgs((m) => [...m, { id: crypto.randomUUID(), role: 'ASISTENTE', content: (e as Error).message }])
    } finally {
      setBusy(false)
    }
  }
  return (
    <>
      <PageHead title="Asistente IA" note={status.data && (status.data.generative ? `Responde ${PROVIDER[status.data.provider]}${status.data.anonymize ? ', con los datos personales sustituidos' : ''}.` : 'Modo local: busca en sus datos y documentos sin enviar nada fuera. No redacta como un modelo generativo.')} />
      <AiTabs />
      <div className={`split ${browse ? '' : 'open'}`}>
        <div>
          <div style={{ padding: 12 }}><Button onClick={() => { set({ c: null }); setBrowse(false) }} style={{ width: '100%' }}>Nueva conversación</Button></div>
          {list.data?.map((c) => <div key={c.id} className="row" style={{ flexWrap: 'nowrap', gap: 0 }}><button className={`thread ${c.id === values.c ? 'active' : ''}`} style={{ flex: 1, minWidth: 0, textAlign: 'left' }} onClick={() => { set({ c: c.id, caseId: c.caseId }); setBrowse(false) }}><span style={{ display: 'block', overflow: 'hidden', textOverflow: 'ellipsis' }}>{c.title}</span><small className="muted">{date(c.createdAt)} {c.caseReference}</small></button><button className="icon" aria-label={`Borrar la conversación ${c.title}`} onClick={() => run(async () => { await del('/api/ai/conversations/' + c.id); if (c.id === values.c) set({ c: null }) }, 'Conversación borrada')}>×</button></div>)}
        </div>
        <div>
          <div className="talk-head" style={{ display: 'grid', gap: 6 }}><Button small className="burger" onClick={() => setBrowse(true)}>Ver conversaciones</Button><Picker kind="case" value={values.caseId ?? null} initialLabel={kase.data ? `${kase.data.case.reference} ${kase.data.case.title}` : undefined} onChange={(id) => set({ caseId: id })} placeholder="Centrar en un expediente (opcional)" /></div>
          <div className="talk" aria-live="polite" tabIndex={0} aria-label="Conversación">
            {msgs.length === 0 && !busy && <div className="stack"><p>Pregunte por expedientes, plazos, facturas o el contenido de los documentos. Solo ve lo que usted puede ver, y cita de dónde sale cada dato.</p><div className="row">{EXAMPLES.map((e) => <Button key={e} small onClick={() => ask(e)}>{e}</Button>)}</div></div>}
            {msgs.map((m) => (
              <div key={m.id} className={`msg ${m.role === 'USUARIO' ? 'out' : ''}`} style={m.actions?.length ? { width: '82%' } : undefined}>
                <pre>{m.content}</pre>
                {!!m.sources?.length && <div className="sources"><strong>Fuentes</strong>{m.sources.map((s) => <div key={s.n}>[{s.n}] <button className="link" onClick={() => setDoc(s.documentId)}>{s.documentName}, página {s.page}</button> {s.caseId && <Link to={'/expedientes/' + s.caseId}><Ref>{s.caseReference}</Ref></Link>}<br /><q>{s.quote}</q></div>)}</div>}
                {m.actions?.map((a) => <div key={a.id} style={{ marginTop: 10 }}><Proposal a={a} /></div>)}
                {m.note && <small>{m.note}</small>}
              </div>
            ))}
            {busy && <div className="msg"><span className="muted">Consultando…</span></div>}
            <div ref={end} />
          </div>
          <form className="compose" onSubmit={(e) => { e.preventDefault(); ask(text) }}>
            <div className="row" style={{ flexWrap: 'nowrap', alignItems: 'flex-end' }}><textarea aria-label="Su consulta" rows={2} maxLength={6000} value={text} placeholder="Escriba su consulta" onChange={(e) => setText(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); ask(text) } }} /><Button kind="primary" type="submit" disabled={!text.trim() || busy} aria-label="Enviar consulta"><Send size={17} /></Button></div>
            <small className="muted">Compruebe las respuestas antes de usarlas. No sustituyen el criterio profesional.</small>
          </form>
        </div>
      </div>
      {status.error && <Notice tone="red">{status.error.message}</Notice>}
      {doc && <DocumentDialog id={doc} onClose={() => setDoc('')} />}
    </>
  )
}

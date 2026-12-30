import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { del, post, put } from '../lib/api'
import { date, dateTime } from '../lib/format'
import { useAct, useApi, useFilters, type Page } from '../lib/hooks'
import { CHANNEL, MESSAGE, options } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Confirm, Empty, FilterDate, FilterSelect, Filters, Load, Notice, PageHead, Pager, Ref, SearchBox } from '../ui'
import { FilterEntity, FormModal } from '../ui/form'
import { DocumentDialog } from './Documents'

export type Thread = { id: string; channel: string; subject: string; clientId: string | null; clientName: string | null; caseId: string | null; caseReference: string | null; status: string; awaitingReply: boolean; lastMessageAt: string; lastBody: string | null; drafts: number }
type Message = { id: string; direction: string; authorName: string | null; recipient: string | null; body: string; status: string; aiGenerated: boolean; approvedByName: string | null; sentAt: string | null; error: string | null; createdAt: string; documents: string[]; documentIds: string[] }

export function NewThread({ onClose, caseId, caseLabel, clientId, clientLabel }: { onClose: () => void; caseId?: string; caseLabel?: string; clientId?: string; clientLabel?: string }) {
  const go = useNavigate()
  return <FormModal title="Nuevo mensaje" initial={{ channel: 'EMAIL', caseId, clientId, documentIds: [] }} submit="Guardar borrador" done="Borrador guardado. Revíselo antes de enviarlo" onClose={onClose}
    fields={[{ name: 'channel', label: 'Canal', type: 'select', required: true, options: options(CHANNEL) }, { name: 'caseId', label: 'Expediente', type: 'case', initialLabel: caseLabel }, { name: 'clientId', label: 'Cliente', type: 'client', initialLabel: clientLabel, show: (v) => v.channel !== 'INTERNO' && !v.caseId }, { name: 'subject', label: 'Asunto', required: true, max: 250 }, { name: 'body', label: 'Mensaje', type: 'textarea', rows: 7, required: true }, { name: 'documentIds', label: 'Adjuntar documentos del expediente', type: 'documents', show: (v) => v.channel !== 'INTERNO' }]}
    onSubmit={async (v) => { const r = await post<{ id: string }>('/api/threads', { ...v, clientId: v.clientId ?? clientId ?? null, documentIds: v.documentIds ?? [] }); go('/comunicaciones/' + r.id) }} />
}

export function Comms() {
  const { id } = useParams()
  const { values, set, query } = useFilters()
  const q = useApi<Page<Thread>>('/api/threads' + query(), { keep: true, poll: 30_000 })
  const [create, setCreate] = useState(false)
  const keep = query()
  return (
    <>
      <PageHead title="Comunicaciones"><Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Nuevo mensaje</Button></PageHead>
      <Filters><SearchBox placeholder="Asunto, cliente o texto" /><FilterSelect name="channel" label="Canal" options={options(CHANNEL)} /><FilterSelect name="status" label="Situación" options={[['ABIERTO', 'Abiertas'], ['CERRADO', 'Cerradas']]} />
        <FilterDate name="from" label="Desde" /><FilterDate name="to" label="Hasta" /><FilterEntity kind="client" /><FilterEntity kind="case" />
        <label className="inline"><input type="checkbox" style={{ width: 17 }} checked={values.awaiting === 'true'} onChange={(e) => set({ awaiting: e.target.checked ? 'true' : null })} />Sin responder</label><label className="inline"><input type="checkbox" style={{ width: 17 }} checked={values.drafts === 'true'} onChange={(e) => set({ drafts: e.target.checked ? 'true' : null })} />Con borradores</label></Filters>
      <div className={`split ${id ? 'open' : ''}`}>
        <div><Load q={q}>{(p) => p.items.length === 0 ? <Empty title="Sin conversaciones" /> : <>{p.items.map((t) => (
          <Link key={t.id} to={`/comunicaciones/${t.id}${keep}`} className={`thread ${t.id === id ? 'active' : ''}`} aria-current={t.id === id ? 'page' : undefined}>
            <div className="row between"><strong>{t.clientName ?? 'Interno'}</strong><small className="muted">{date(t.lastMessageAt)}</small></div>
            <div>{t.subject}</div><p>{t.lastBody}</p>
            <div className="row" style={{ marginTop: 4 }}><Badge>{CHANNEL[t.channel]}</Badge>{t.awaitingReply && <Badge tone="amber">Sin responder</Badge>}{t.drafts > 0 && <Badge tone="blue">Borrador</Badge>}{t.caseReference && <Ref>{t.caseReference}</Ref>}</div>
          </Link>
        ))}<div style={{ padding: '0 14px' }}><Pager page={p} onPage={(n) => set({ page: n || null })} /></div></>}</Load></div>
        <div>{id ? <Conversation key={id} id={id} back={'/comunicaciones' + keep} /> : <Empty title="Elija una conversación">Aquí se reúnen los correos, WhatsApp, mensajes del portal y notas internas.</Empty>}</div>
      </div>
      {create && <NewThread onClose={() => setCreate(false)} />}
    </>
  )
}

function Conversation({ id, back }: { id: string; back: string }) {
  const q = useApi<{ thread: Thread; messages: Message[] }>('/api/threads/' + id, { poll: 20_000 })
  const { run, busy } = useAct()
  const can = useCan()
  const [text, setText] = useState('')
  const [internal, setInternal] = useState(false)
  const [mode, setMode] = useState('')
  const [doc, setDoc] = useState('')
  const [send, setSend] = useState<Message | null>(null)
  const [edit, setEdit] = useState<Message | null>(null)
  return (
    <Load q={q}>{({ thread: t, messages }) => (
      <>
        <div className="talk-head row between">
          <div><Link to={back} className="burger" style={{ marginBottom: 4 }}>Volver a la lista</Link><h2>{t.subject}</h2><p className="muted">{CHANNEL[t.channel]}{t.clientId && <>, <Link to={'/clientes/' + t.clientId}>{t.clientName}</Link></>}{t.caseId && <>, <Link to={'/expedientes/' + t.caseId}>{t.caseReference}</Link></>}</p></div>
          <div className="row">{t.channel !== 'INTERNO' && t.channel !== 'PORTAL' && <Button small onClick={() => setMode('received')}>Anotar respuesta recibida</Button>}<Button small onClick={() => run(() => post(`/api/threads/${id}/close`, { value: t.status === 'ABIERTO' }), t.status === 'ABIERTO' ? 'Conversación cerrada' : 'Conversación abierta')}>{t.status === 'ABIERTO' ? 'Cerrar' : 'Reabrir'}</Button></div>
        </div>
        <div className="talk" tabIndex={0} aria-label="Mensajes">
          {messages.map((m) => (
            <div key={m.id} className={`msg ${m.direction === 'ENTRANTE' ? '' : m.direction === 'INTERNO' ? 'note' : 'out'} ${m.status === 'BORRADOR' ? 'draft' : ''}`}>
              {m.status === 'BORRADOR' && <div className="row" style={{ marginBottom: 6 }}><Badge tone="amber">{m.aiGenerated ? 'Borrador de la IA, sin enviar' : 'Borrador, sin enviar'}</Badge></div>}
              <pre>{m.body}</pre>
              {m.documents.length > 0 && <div className="row" style={{ marginTop: 6 }}>{m.documents.map((n, i) => <button key={i} className="link" onClick={() => setDoc(m.documentIds[i])}>{n}</button>)}</div>}
              <small>{m.direction === 'INTERNO' ? 'Nota interna de ' : ''}{m.authorName ?? t.clientName}, {dateTime(m.sentAt ?? m.createdAt)}{['SIMULADO', 'ERROR'].includes(m.status) && <>. <Badge code={m.status}>{MESSAGE[m.status]}</Badge></>}{m.approvedByName && `. Revisado por ${m.approvedByName}`}</small>
              {m.error && <Notice tone="red">{m.error}</Notice>}
              {['BORRADOR', 'ERROR'].includes(m.status) && m.direction === 'SALIENTE' && <div className="row" style={{ marginTop: 9 }}><Button small kind="primary" onClick={() => setSend(m)}>{m.status === 'ERROR' ? 'Volver a enviar' : 'Revisar y enviar'}</Button>{m.status === 'BORRADOR' && <><Button small onClick={() => setEdit(m)}>Editar</Button><Button small onClick={() => run(() => del('/api/messages/' + m.id), 'Borrador eliminado')}>Descartar</Button></>}</div>}
            </div>
          ))}
        </div>
        {t.status === 'ABIERTO' && (
          <form className="compose" onSubmit={async (e) => { e.preventDefault(); if (!text.trim()) return; const r = await run(async () => { await post(`/api/threads/${id}/messages`, { body: text, internal: internal || t.channel === 'INTERNO', documentIds: [] }); return true }, internal || t.channel === 'INTERNO' ? 'Nota guardada' : 'Borrador guardado'); if (r) setText('') }}>
            <textarea aria-label="Escribir" rows={3} value={text} onChange={(e) => setText(e.target.value)} placeholder={internal || t.channel === 'INTERNO' ? 'Nota que solo verá el equipo' : 'Escriba la respuesta'} />
            <div className="row between">{t.channel !== 'INTERNO' ? <label className="row"><input type="checkbox" checked={internal} onChange={(e) => setInternal(e.target.checked)} />Nota interna</label> : <span />}<div className="row">{can('ai.use') && t.channel !== 'INTERNO' && <Button onClick={() => setMode('suggest')}>Redactar con IA</Button>}<Button kind="primary" type="submit" busy={busy} disabled={!text.trim()}>{internal || t.channel === 'INTERNO' ? 'Guardar nota' : 'Guardar borrador'}</Button></div></div>
          </form>
        )}
        {mode === 'received' && <FormModal title="Anotar respuesta recibida" fields={[{ name: 'body', label: 'Texto recibido', type: 'textarea', required: true }]} submit="Anotar" done="Respuesta anotada" onClose={() => setMode('')} onSubmit={(v) => post(`/api/threads/${id}/received`, v)} />}
        {mode === 'suggest' && <FormModal title="Redactar con IA" intro={<p className="muted">Quedará como borrador. Nada se envía sin que usted lo revise.</p>} fields={[{ name: 'instructions', label: 'Qué quiere comunicar', type: 'textarea', required: true, max: 4000 }]} submit="Preparar borrador" done="Borrador preparado" onClose={() => setMode('')} onSubmit={(v) => post(`/api/threads/${id}/suggest`, v)} />}
        {edit && <FormModal title="Editar borrador" initial={{ body: edit.body }} fields={[{ name: 'body', label: 'Mensaje', type: 'textarea', rows: 10, required: true }]} submit="Guardar" done="Borrador actualizado" onClose={() => setEdit(null)} onSubmit={(v) => put('/api/messages/' + edit.id, { ...v, internal: false, documentIds: edit.documentIds })} />}
        {send && <Confirm title="Enviar este mensaje" action="Enviar" onClose={() => setSend(null)} onConfirm={() => run(() => post(`/api/messages/${send.id}/send`), 'Mensaje tramitado')}><p>Por {CHANNEL[t.channel].toLowerCase()} a {t.clientName}{send.recipient ? ` (${send.recipient})` : ''}.</p><div className="msg" style={{ maxWidth: 'none', maxHeight: 260, overflow: 'auto' }}><pre>{send.body}</pre></div>{send.documents.length > 0 && <p>Adjuntos: {send.documents.join(', ')}</p>}</Confirm>}
        {doc && <DocumentDialog id={doc} onClose={() => setDoc('')} />}
      </>
    )}</Load>
  )
}

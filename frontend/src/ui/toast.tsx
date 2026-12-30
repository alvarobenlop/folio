import { CircleAlert, CircleCheck, X } from 'lucide-react'
import { useSyncExternalStore } from 'react'

type T = { id: number; text: string; kind: 'ok' | 'error' }
let list: T[] = []
let seq = 0
const subs = new Set<() => void>()
const emit = (next: T[]) => { list = next; subs.forEach((s) => s()) }

export function toast(text: string, kind: T['kind'] = 'ok') {
  const id = ++seq
  emit([...list.filter((t) => t.text !== text), { id, text, kind }].slice(-4))
  setTimeout(() => emit(list.filter((t) => t.id !== id)), kind === 'ok' ? 4500 : 9000)
}

export function Toasts() {
  const items = useSyncExternalStore((f) => { subs.add(f); return () => subs.delete(f) }, () => list)
  return (
    <div className="toasts" aria-live="polite" role="status" popover="manual" ref={(el) => {
      // Capa superior: se ve también con un diálogo abierto. Se reabre para quedar por encima de él.
      if (!el) return
      if (el.matches(':popover-open')) el.hidePopover()
      if (items.length) el.showPopover()
    }}>
      {items.map((t) => (
        <div key={t.id} className={`toast ${t.kind}`}>
          {t.kind === 'ok' ? <CircleCheck size={18} aria-hidden /> : <CircleAlert size={18} aria-hidden />}
          <span>{t.text}</span>
          <button className="icon" aria-label="Cerrar aviso" onClick={() => emit(list.filter((x) => x.id !== t.id))}><X size={16} /></button>
        </div>
      ))}
    </div>
  )
}

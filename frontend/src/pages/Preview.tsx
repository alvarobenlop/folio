import { useEffect, useState } from 'react'
import { post } from '../lib/api'
import { Notice, Skeleton } from '../ui'

/** Enlace temporal firmado: el archivo nunca tiene una dirección pública fija. */
export function Preview({ id, mime, version, base = '/api/documents/' }: { id: string; mime: string; version?: number; base?: string }) {
  const [url, setUrl] = useState('')
  const [error, setError] = useState('')
  const can = mime === 'application/pdf' || mime.startsWith('image/') || mime.startsWith('text/')
  useEffect(() => {
    if (!can) return
    let live = true
    post<{ url: string }>(`${base}${id}/link`, { versionNo: version ?? null, inline: true }).then((r) => live && setUrl(r.url), (e) => live && setError(e.message))
    return () => { live = false }
  }, [id, version, can, base])
  if (!can) return <p className="muted">Este formato no tiene vista previa. Descárguelo o consulte el texto extraído.</p>
  if (error) return <Notice tone="red">{error}</Notice>
  // Con la altura definitiva desde el principio: si el visor creciera al llegar, movería lo que hay debajo mientras alguien pulsa.
  if (!url) return <div className="viewer"><Skeleton rows={6} /></div>
  return mime.startsWith('image/') ? <img className="viewer" src={url} alt="Vista previa del documento" /> : <iframe className="viewer" src={url} title="Vista previa del documento" />
}

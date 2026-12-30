import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { post } from '../lib/api'
import { useTitle } from '../lib/hooks'
import { useAuth } from '../lib/session'
import { Button, Notice } from '../ui'
import { Form } from '../ui/form'

/** Un archivador visto de frente: lomos con los colores de área de los expedientes. */
const Spines = () => {
  const colors = ['#3b6ea8', '#2f7d6d', '#b0762b', '#8a5a9e', '#9b3d4a', '#5b6b7f', '#2c8aa6', '#a8573b', '#6d7a2f', '#4b5fb0']
  const widths = Array.from({ length: 13 }, (_, i) => [58, 40, 74, 48, 62, 44][i % 6])
  return (
    <div className="folder" aria-hidden>
      <svg viewBox="0 0 700 900" preserveAspectRatio="xMidYMid slice">
        {widths.map((w, i) => {
          const h = [560, 610, 520, 640, 580][i % 5], at = widths.slice(0, i).reduce((a, x) => a + x + 5, 0)
          return <g key={i}><rect x={at} y={900 - h} width={w} height={h} rx="3" fill={colors[i % 10]} opacity=".9" /><rect x={at + 8} y={900 - h + 34} width={w - 16} height="92" rx="1.5" fill="#fff" opacity=".93" /><path d={`M${at + 14} ${900 - h + 56}h${w - 28}M${at + 14} ${900 - h + 72}h${w - 34}M${at + 14} ${900 - h + 88}h${w - 28}`} stroke={colors[i % 10]} strokeWidth="3" /></g>
        })}
      </svg>
    </div>
  )
}

function Gate({ title, children }: { title: string; children: React.ReactNode }) {
  useTitle(title)
  return (
    <main className="gate" style={{ padding: 0, maxWidth: 'none' }}>
      <div><div className="stack"><Link to="/" className="brand" style={{ paddingBottom: 14 }}><img src="/favicon.svg" alt="" />Folio</Link><h1>{title}</h1>{children}</div></div>
      <Spines />
    </main>
  )
}

export function Login({ mfa, next }: { mfa?: boolean; next: string }) {
  const { refresh } = useAuth()
  const go = useNavigate()
  const done = async () => { await refresh(); if (next !== '/acceso') go(next, { replace: true }) }
  if (mfa) return (
    <Gate title="Verificación en dos pasos">
      <p className="muted">Escriba el código de su aplicación de autenticación. También sirve un código de recuperación.</p>
      <Form fields={[{ name: 'code', label: 'Código', required: true, autoComplete: 'one-time-code' }]} submit="Entrar" onSubmit={async (v) => { await post('/api/auth/mfa', v); await done() }} />
      <button className="link" onClick={async () => { await post('/api/auth/logout').catch(() => {}); refresh() }}>Usar otra cuenta</button>
    </Gate>
  )
  return (
    <Gate title="Acceda a su despacho">
      <Form fields={[{ name: 'email', label: 'Correo', type: 'email', required: true, autoComplete: 'username' }, { name: 'password', label: 'Contraseña', type: 'password', required: true, autoComplete: 'current-password' }]} submit="Entrar" onSubmit={async (v) => { await post('/api/auth/login', v); await done() }} />
      <Link to="/recuperar">He olvidado la contraseña</Link>
    </Gate>
  )
}

export function Forgot() {
  const [sent, setSent] = useState(false)
  return (
    <Gate title="Recuperar el acceso">
      {sent ? <Notice tone="green">Si el correo tiene una cuenta, recibirá un enlace para elegir otra contraseña. Caduca en una hora.</Notice>
        : <Form fields={[{ name: 'email', label: 'Correo', type: 'email', required: true, autoComplete: 'username' }]} submit="Enviar enlace" onSubmit={async (v) => { await post('/api/auth/password/forgot', v); setSent(true) }} />}
      <Link to="/">Volver al acceso</Link>
    </Gate>
  )
}

export function Activate({ reset }: { reset?: boolean }) {
  const [params] = useSearchParams()
  const [ok, setOk] = useState(false)
  const { refresh } = useAuth()
  const go = useNavigate()
  const token = params.get('token')
  return (
    <Gate title={reset ? 'Elija una contraseña nueva' : 'Active su cuenta'}>
      {!token ? <Notice tone="red">El enlace está incompleto. Ábralo directamente desde el correo que recibió.</Notice>
        : ok ? <><Notice tone="green">Contraseña guardada. Ya puede entrar.</Notice><Button kind="primary" onClick={async () => { await refresh(); go('/') }}>Ir al acceso</Button></>
          : <Form fields={[{ name: 'password', label: 'Contraseña nueva', type: 'password', required: true, autoComplete: 'new-password', hint: 'Mínimo 12 caracteres.' }, { name: 'again', label: 'Repita la contraseña', type: 'password', required: true, autoComplete: 'new-password' }]} submit="Guardar contraseña"
            onSubmit={async (v) => { if (v.password !== v.again) throw Object.assign(new Error('Las contraseñas no coinciden'), { fields: { again: 'No coincide con la anterior' } }); await post('/api/auth/password/reset', { token, password: v.password }); setOk(true) }} />}
    </Gate>
  )
}

export function VerifyEmail() {
  const [params] = useSearchParams()
  const [state, setState] = useState('')
  return (
    <Gate title="Verificar el correo">
      {state ? <Notice tone={state === 'ok' ? 'green' : 'red'}>{state === 'ok' ? 'Correo verificado.' : state}</Notice>
        : <Button kind="primary" onClick={() => post('/api/auth/verify-email', { token: params.get('token') ?? '' }).then(() => setState('ok'), (e) => setState(e.message))}>Confirmar mi correo</Button>}
      <Link to="/">Continuar a Folio</Link>
    </Gate>
  )
}

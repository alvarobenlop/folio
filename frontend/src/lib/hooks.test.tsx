import { act, fireEvent, screen, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { fail, mount } from '../../test/render'
import { useAct, useApi, useFilters } from './hooks'
import { useCan } from './session'

function Filters() {
  const { values, set, query } = useFilters()
  return <><output>{query({ size: 25 })}</output><button onClick={() => set({ q: 'ruiz' })}>buscar</button><button onClick={() => set({ page: 2 })}>página</button><button onClick={() => set({ q: '' })}>limpiar {values.q}</button></>
}
function Counter({ path }: { path: string | null }) {
  const q = useApi<{ n: number }>(path)
  const { run, busy } = useAct()
  return <><output>{q.data?.n ?? q.error?.message ?? 'nada'}</output><button disabled={busy} onClick={() => run(async () => { await fetch('/api/sumar', { method: 'POST' }) }, 'Sumado')}>sumar</button><button onClick={() => run(async () => { throw new Error('No se pudo') })}>romper</button></>
}
function Gate() {
  const can = useCan()
  return <output>{can('cases.write') ? 'puede' : 'no puede'}{can('audit.read') ? ' y audita' : ''}</output>
}

describe('hooks', () => {
  it('los filtros viven en la dirección y cambiar uno vuelve a la primera página', () => {
    mount(<Filters />, {}, [], '/?estado=ABIERTO')
    const out = () => document.querySelector('output')!.textContent
    expect(out()).toBe('?estado=ABIERTO&size=25')
    fireEvent.click(screen.getByText('página'))
    expect(out()).toContain('page=2')
    fireEvent.click(screen.getByText('buscar'))
    expect(out()).toBe('?estado=ABIERTO&q=ruiz&size=25')
    fireEvent.click(screen.getByText(/limpiar/))
    expect(out()).toBe('?estado=ABIERTO&size=25')
  })
  it('sin ruta no se pide nada; con ruta, una acción refresca lo que se ve', async () => {
    const none = mount(<Counter path={null} />)
    expect(document.querySelector('output')!.textContent).toBe('nada')
    expect(none.calls.filter((c) => c.path !== '/api/auth/session')).toHaveLength(0)
    none.unmount()
    let n = 1
    mount(<Counter path="/api/contador" />, { '/api/contador': () => ({ n }), '/api/sumar': () => { n++; return {} } })
    await screen.findByText('1')
    fireEvent.click(screen.getByText('sumar'))
    await screen.findByText('2')
    await screen.findByText('Sumado')
  })
  it('un fallo se cuenta y no deja la pantalla ocupada', async () => {
    mount(<Counter path="/api/contador" />, { '/api/contador': () => fail(403, 'SIN_PERMISO', 'Operación no permitida') })
    await screen.findByText('Operación no permitida')
    await act(async () => { fireEvent.click(screen.getByText('romper')) })
    await screen.findByText('No se pudo')
    await waitFor(() => expect((screen.getByText('sumar') as HTMLButtonElement).disabled).toBe(false))
  })
  it('los permisos salen de la sesión', async () => {
    mount(<Gate />, {}, ['cases.write'])
    await screen.findByText('puede')
  })
})

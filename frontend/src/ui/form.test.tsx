import { fireEvent, screen, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { fail, mount } from '../../test/render'
import { post } from '../lib/api'
import { ChangeStatus } from '../pages/CaseDetail'
import { clean, Form, type Field } from './form'

const fields: Field[] = [
  { name: 'name', label: 'Nombre', required: true }, { name: 'email', label: 'Correo', type: 'email' }, { name: 'kind', label: 'Tipo', type: 'select', required: true, options: [['P', 'Persona'], ['E', 'Empresa']] },
  { name: 'company', label: 'Razón social', required: true, show: (v) => v.kind === 'E' }, { name: 'amount', label: 'Importe', type: 'number' }, { name: 'tags', label: 'Etiquetas', type: 'tags' },
]
const type = (label: RegExp | string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

describe('formulario', () => {
  it('no envía con datos obligatorios vacíos o un correo mal escrito, y lo señala en el campo', async () => {
    const send = vi.fn(async () => {})
    mount(<Form fields={fields} submit="Guardar" onSubmit={send} />)
    type(/Correo/, 'sin-arroba')
    fireEvent.click(screen.getByText('Guardar'))
    expect(send).not.toHaveBeenCalled()
    const name = screen.getByLabelText('Nombre')
    expect(name.getAttribute('aria-invalid')).toBe('true')
    expect(document.getElementById(name.getAttribute('aria-describedby')!)!.textContent).toBe('Este dato es obligatorio')
    expect(screen.getByText(/correo válido/)).toBeTruthy()
    await waitFor(() => expect(document.activeElement).toBe(name))
  })
  it('solo exige los campos que se ven y envía cada dato en su formato', async () => {
    const send = vi.fn(async () => {})
    mount(<Form fields={fields} submit="Guardar" onSubmit={send} />)
    type('Nombre', 'Rosa')
    type('Tipo', 'E')
    fireEvent.click(screen.getByText('Guardar'))
    expect(send).not.toHaveBeenCalled()
    type('Tipo', 'P')
    type(/Importe/, '12.5')
    type(/Etiquetas/, 'uno, , dos')
    fireEvent.click(screen.getByText('Guardar'))
    await waitFor(() => expect(send).toHaveBeenCalledWith({ name: 'Rosa', email: null, kind: 'P', company: null, amount: 12.5, tags: ['uno', 'dos'] }))
  })
  it('coloca el error del servidor en su campo y conserva lo escrito', async () => {
    mount(<Form fields={fields} initial={{ kind: 'P' }} submit="Guardar" onSubmit={(v) => post('/api/x', v)} />, { '/api/x': () => fail(422, 'NO_VALIDO', 'Revise los datos', { name: 'Ya existe', otro: 'Falta el despacho' }) })
    type('Nombre', 'Rosa')
    fireEvent.click(screen.getByText('Guardar'))
    await screen.findByText('Ya existe')
    expect(screen.getByRole('alert').textContent).toBe('Falta el despacho')
    expect((screen.getByLabelText('Nombre') as HTMLInputElement).value).toBe('Rosa')
  })
  it('limpia lo oculto', () => {
    expect(clean([{ name: 'ok', label: '', type: 'checkbox', show: () => false }, { name: 'x', label: '' }], { ok: true, x: '' })).toEqual({ ok: false, x: null })
  })
})

describe('cambiar el estado de un expediente', () => {
  it('si quedan asuntos abiertos, los enseña y pide confirmar antes de cerrar', async () => {
    const close = vi.fn()
    const { calls } = mount(<ChangeStatus id="k1" current="abierto" onClose={close} />, {
      '/api/catalogs': { areas: [], taxes: [], regions: [], statuses: [{ id: 'abierto', name: 'Abierto', category: 'ABIERTO', active: true, position: 0 }, { id: 'cerrado', name: 'Cerrado', category: 'CERRADO', active: true, position: 1 }] },
      'POST /api/cases/k1/status': (c: { body: any }) => (c.body.confirmed ? {} : fail(409, 'PENDIENTES', 'Quedan asuntos abiertos: 2 plazos sin cumplir')),
    })
    await screen.findByText('Cerrado')
    type('Estado', 'cerrado')
    expect(screen.queryByLabelText(/de todos modos/)).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Cambiar estado', hidden: true }))
    await screen.findByText(/2 plazos sin cumplir/)
    expect(close).not.toHaveBeenCalled()
    fireEvent.click(screen.getByLabelText(/de todos modos/))
    fireEvent.click(screen.getByRole('button', { name: 'Cambiar estado', hidden: true }))
    await waitFor(() => expect(close).toHaveBeenCalled())
    expect(calls.filter((c) => c.method === 'POST').map((c) => c.body.confirmed)).toEqual([false, true])
  })
})

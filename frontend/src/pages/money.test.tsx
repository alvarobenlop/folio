import { act, fireEvent, screen, waitFor } from '@testing-library/react'
import { expect, it } from 'vitest'
import { mount } from '../../test/render'
import { InvoiceCaseForm } from './Money'

it('lo que se desmarca al facturar sigue desmarcado aunque la lista se actualice sola', async () => {
  const entry = (id: string, amount: number) => ({ id, workedOn: '2026-12-01', activityType: 'Estudio', description: id, minutes: 60, amount })
  let items = [entry('una', 100), entry('dos', 40)]
  const { client } = mount(<InvoiceCaseForm caseId="c1" onClose={() => {}} />, { '/api/time-entries': () => ({ items, total: items.length }), '/api/expenses': () => ({ items: [], total: 0 }) })
  await screen.findByText('una')
  const boxes = () => screen.getAllByLabelText('Seleccionar fila') as HTMLInputElement[]
  expect(boxes().map((b) => b.checked)).toEqual([true, true])
  fireEvent.click(boxes()[1])
  items = [...items, entry('tres', 10)]
  await act(() => client.invalidateQueries())
  await screen.findByText('tres')
  await waitFor(() => expect(boxes().map((b) => b.checked)).toEqual([true, false, true]))
  expect(document.body.textContent).toMatch(/110,00/)
})

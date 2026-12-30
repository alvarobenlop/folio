import { render, screen } from '@testing-library/react'
import { expect, test } from 'vitest'
import { AuditChanges } from './audit'

test('un cambio se lee como antes y después, sin JSON a la vista', () => {
  render(<AuditChanges changes={{ phone: { antes: null, despues: '600 111 222' }, marketingConsent: { antes: 'false', despues: 'true' }, cliente: 'Olga' }} />)
  const cells = (name: RegExp) => [...screen.getByRole('row', { name }).querySelectorAll('td')].map((c) => c.textContent)
  expect(cells(/Teléfono/)).toEqual(['Teléfono', 'vacío', '600 111 222'])
  expect(cells(/comerciales/)).toEqual(['Acepta comunicaciones comerciales', 'no', 'sí'])
  expect(cells(/cliente/)).toEqual(['cliente', '', 'Olga'])
  expect(document.body.textContent).not.toContain('{')
})

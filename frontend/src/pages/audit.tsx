/** Cambios de un registro de auditoría: { campo: { antes, despues } } si se modificó, o { campo: valor } si es un dato suelto. */
const show = (v: unknown) => (v === null || v === undefined || v === '' ? 'vacío' : v === true || v === 'true' ? 'sí' : v === false || v === 'false' ? 'no' : typeof v === 'object' ? JSON.stringify(v) : String(v))
const FIELDS: Record<string, string> = {
  title: 'Título', type: 'Tipo', startsAt: 'Empieza', endsAt: 'Termina', location: 'Lugar', caseId: 'Expediente', clientId: 'Cliente', userId: 'Persona', notes: 'Notas', visibleToClient: 'Visible para el cliente', status: 'Estado', ruleId: 'Regla', notifiedOn: 'Fecha de notificación', startsOn: 'Empieza a contar', quantity: 'Duración', unit: 'Unidad', computedDueOn: 'Vencimiento calculado', dueOn: 'Vence', graceUntil: 'Día de gracia', court: 'Órgano judicial', regionCode: 'Comunidad', localCalendarId: 'Calendario local', responsibleId: 'Responsable', origin: 'Origen', sourceDocumentId: 'Documento de origen', calculation: 'Cálculo', confirmedBy: 'Confirmado por', confirmedAt: 'Confirmado el', completedAt: 'Terminado el', completedBy: 'Terminado por', description: 'Descripción', assigneeId: 'Asignada a', priority: 'Prioridad', reference: 'Referencia', areaId: 'Área', procedureType: 'Procedimiento', jurisdiction: 'Jurisdicción', statusId: 'Estado', phase: 'Fase', judicialDistrict: 'Partido judicial', courtNumber: 'Número de autos', nig: 'NIG', openedOn: 'Apertura', closedOn: 'Cierre', feeType: 'Honorarios', agreedFee: 'Importe acordado', portalVisible: 'Visible en el portal', portalStatus: 'Estado en el portal', kind: 'Tipo', firstName: 'Nombre', lastName: 'Apellidos', legalName: 'Razón social', taxId: 'NIF', birthDate: 'Fecha de nacimiento', phone: 'Teléfono', email: 'Correo', address: 'Dirección', postalCode: 'Código postal', city: 'Localidad', province: 'Provincia', country: 'País', since: 'Cliente desde', source: 'Procedencia', commPreference: 'Comunicación preferida', privacyInformedAt: 'Informado de privacidad', marketingConsent: 'Acepta comunicaciones comerciales', displayName: 'Nombre visible', name: 'Nombre', area: 'Área', matter: 'Asunto', estimatedValue: 'Valor estimado', nextAction: 'Siguiente paso', followUpOn: 'Siguiente contacto', convertedAt: 'Convertido el', year: 'Año', number: 'Número',
}
const words = (k: string) => FIELDS[k] ?? k.replace(/([A-Z])/g, ' $1').replaceAll('_', ' ').toLowerCase()

export function AuditChanges({ changes }: { changes: unknown }) {
  if (!changes || typeof changes !== 'object') return <p>{show(changes)}</p>
  return (
    <div className="table-wrap"><table>
      <thead><tr><th>Campo</th><th>Antes</th><th>Después</th></tr></thead>
      <tbody>{Object.entries(changes).map(([k, v]) => {
        const change = v && typeof v === 'object' && 'despues' in v ? (v as { antes?: unknown; despues: unknown }) : null
        return <tr key={k}><td>{words(k)}</td><td className="muted">{change && show(change.antes)}</td><td>{show(change ? change.despues : v)}</td></tr>
      })}</tbody>
    </table></div>
  )
}

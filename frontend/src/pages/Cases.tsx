import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { date } from '../lib/format'
import { useApi, useCatalogs, useFilters, useStaff, type Page } from '../lib/hooks'
import { CATEGORY, options } from '../lib/labels'
import { useCan } from '../lib/session'
import { Badge, Button, Dot, Due, Empty, FilterSelect, Filters, List, PageHead, Panel, Ref, SearchBox } from '../ui'
import { NewCase } from './quick'

type Row = { id: string; reference: string; title: string; clientId: string; clientName: string; areaName: string; areaColor: string; statusName: string; statusCategory: string; responsibleName: string; openedOn: string; courtNumber: string | null; nextDeadline: string | null }

export function Cases() {
  const { query } = useFilters()
  const q = useApi<Page<Row>>('/api/cases' + query(), { keep: true })
  const catalogs = useCatalogs()
  const staff = useStaff()
  const can = useCan()
  const [create, setCreate] = useState(false)
  const add = can('cases.write') && <Button kind="primary" onClick={() => setCreate(true)}><Plus size={17} aria-hidden />Abrir expediente</Button>
  return (
    <>
      <PageHead title="Expedientes">{add}</PageHead>
      <Filters>
        <SearchBox placeholder="Referencia, asunto, cliente o autos" />
        <FilterSelect name="category" label="Situación" options={options(CATEGORY)} />
        <FilterSelect name="areaId" label="Área" options={catalogs?.areas.map((a) => [a.id, a.name]) ?? []} />
        <FilterSelect name="statusId" label="Estado" options={catalogs?.statuses.map((s) => [s.id, s.name]) ?? []} />
        <FilterSelect name="responsibleId" label="Responsable" options={staff.map((s) => [s.id, s.name])} />
      </Filters>
      <Panel flush><List q={q} caption="Expedientes" empty={<Empty title="Todavía no hay expedientes" action={add}>Abra el primero: Folio comprobará antes los conflictos de intereses.</Empty>} columns={[
        { key: 'reference', label: 'Referencia', sort: 'reference', render: (c) => <Link to={'/expedientes/' + c.id}><Ref color={c.areaColor}>{c.reference}</Ref></Link> },
        { key: 'title', label: 'Asunto', sort: 'title', wide: true, render: (c) => <><Link to={'/expedientes/' + c.id}>{c.title}</Link><small>{c.courtNumber && `Autos ${c.courtNumber}`}</small></> },
        { key: 'clientName', label: 'Cliente', sort: 'clientName', hide: 'sm', render: (c) => (can('clients.read') ? <Link to={'/clientes/' + c.clientId}>{c.clientName}</Link> : c.clientName) },
        { key: 'areaName', label: 'Área', hide: 'md', render: (c) => <Dot color={c.areaColor}>{c.areaName}</Dot> },
        { key: 'statusName', label: 'Estado', render: (c) => <Badge code={c.statusCategory}>{c.statusName}</Badge> }, { key: 'nextDeadline', label: 'Próximo plazo', sort: 'nextDeadline', render: (c) => c.nextDeadline && <Due day={c.nextDeadline} /> },
        { key: 'responsibleName', label: 'Responsable', hide: 'md' }, { key: 'openedOn', label: 'Apertura', sort: 'openedOn', hide: 'md', render: (c) => date(c.openedOn) },
      ]} /></Panel>
      {create && <NewCase onClose={() => setCreate(false)} />}
    </>
  )
}

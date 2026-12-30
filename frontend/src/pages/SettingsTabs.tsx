import { useCan } from '../lib/session'
import { Tabs } from '../ui'

export function SettingsTabs() {
  const can = useCan()
  return <Tabs label="Configuración" items={[...(can('settings.manage') ? [['/configuracion/despacho', 'Despacho'], ['/configuracion/catalogos', 'Áreas y estados'], ['/configuracion/festivos', 'Fiestas locales'], ['/configuracion/plantillas', 'Plantillas'], ['/configuracion/ia', 'Inteligencia artificial']] : []), ...(can('integrations.manage') ? [['/configuracion/integraciones', 'Integraciones']] : []), ['/configuracion/cuenta', 'Mi cuenta']] as [string, string][]} />
}

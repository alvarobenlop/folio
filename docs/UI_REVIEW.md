# Revisión de la interfaz

Hecha el 29 de diciembre de 2026 con Microsoft Edge y datos ficticios, a 1920×1080, 1366×768, 768×1024 y 390×844.

## Cómo se ha revisado

- **Comprobación automática:** Playwright abre cada pantalla del despacho y del portal en los cuatro tamaños. Falla si algo desborda a lo ancho, no termina de cargar, deja oculta la pestaña abierta, muestra un código interno o provoca un error en la consola.
- **Accesibilidad:** axe con las reglas WCAG 2.1 A y AA, incluido el contraste, a 1920 y a 390 píxeles. Es una comprobación automática: no sustituye a una prueba con lector de pantalla.
- **Revisión a ojo:** las capturas de los cuatro tamaños.

El acceso, el segundo factor, la recuperación de contraseña y los paneles laterales tienen sus propias pruebas en los cuatro tamaños ([access.spec.ts](../frontend/e2e/access.spec.ts), [drawers.spec.ts](../frontend/e2e/drawers.spec.ts)).

## Problemas encontrados y corregidos

| Problema | Dónde | Corrección |
|---|---|---|
| Abrir un plazo calculado con una regla dejaba la pantalla en blanco | Plazos | La interfaz esperaba el cálculo con otra forma. Corregido el tipo y la lectura |
| Los paneles laterales salían con fondo oscuro y no aparecían por debajo de 1024 píxeles | Documentos, notificaciones, tareas | Compartían clase con el menú de navegación. Ahora tienen la suya |
| La pestaña abierta quedaba fuera de la vista en pantallas estrechas | Expediente, facturación, portal | Se desplaza sola hasta ella |
| Códigos internos a la vista, como `VISUALIZAR` | Auditoría, accesos, asistente | Todos tienen su nombre en español |
| Enlaces de los avisos poco distinguibles del texto | Avisos | Subrayados |
| La ventana saltaba al terminar de cargar un PDF | Vista previa | El hueco se reserva desde el principio |
| Textos largos sin cortar en las tablas | Varias tablas | Se parten dentro de su celda |
| Las horas desmarcadas al preparar una factura se volvían a marcar solas | Economía del expediente | Se recuerda lo que la persona descarta |

Tras el último cambio se repitieron las comprobaciones automáticas en los cuatro tamaños, 69 pantallas en cada uno, sin fallos. A ojo se volvió a mirar una parte de esas capturas, sin diferencias visibles.

## Decisiones que conviene conocer

- Las tablas anchas se desplazan a lo ancho dentro de su recuadro en el móvil. La página no desborda.
- A 1920 píxeles el contenido tiene un ancho máximo y queda alineado a la izquierda, para que las líneas sigan siendo legibles.
- En los datos de demostración, el «Recorrido» de un expediente empieza el día en que se crean los datos, aunque su fecha de apertura sea anterior. Es un detalle de los datos ficticios, no de la aplicación.

## Capturas

De la última pasada de pruebas, con datos inventados; por eso algunos nombres llevan letras al azar.

- [Acceso](capturas/acceso.png)
- [Segundo factor](capturas/segundo-factor.png)
- [Panel de inicio](capturas/panel.png)
- [Clientes](capturas/clientes.png)
- [Ficha del cliente](capturas/cliente.png)
- [Conflictos de intereses](capturas/conflictos.png)
- [Expedientes](capturas/expedientes.png)
- [Expediente](capturas/expediente.png)
- [Bitácora](capturas/bitacora.png)
- [Documentos](capturas/documentos.png)
- [Agenda](capturas/agenda.png)
- [Plazos procesales](capturas/plazos.png)
- [Cálculo de un plazo, paso a paso](capturas/calculo-plazo.png)
- [Tareas](capturas/tareas.png)
- [Facturación](capturas/facturacion.png)
- [Auditoría](capturas/auditoria.png)
- [Asistente](capturas/asistente.png)
- [Administración](capturas/administracion.png)
- [Portal del cliente](capturas/portal.png)
- [Expediente a 768 píxeles](capturas/expediente-tableta.png)
- [Panel en el móvil](capturas/panel-movil.png)
- [Portal en el móvil](capturas/portal-movil.png)

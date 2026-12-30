# Auditoría inicial

Fecha: 28 de diciembre de 2026.

## Estado de partida

La carpeta estaba vacía: sin código, dependencias, base de datos ni repositorio. No había nada que conservar ni que migrar, así que todo lo que contiene es nuevo.

## Equipo de desarrollo

| Herramienta | Situación | Consecuencia |
|---|---|---|
| JDK 21, Node 24, Git, Python, Edge | Disponibles | Base del proyecto |
| Maven | No instalado | Se incluye `mvnw` |
| Docker, PostgreSQL, k6 | No instalados | PostgreSQL embebido, carga con Gatling. Los archivos de Docker no se han probado |
| OCR nativo desde Java | Bloqueado por el Control de aplicaciones de Windows | No se tocó la directiva. El OCR es un proceso externo configurable |
| Claves de IA, correo o WhatsApp | No hay | Adaptadores reales probados contra servidores simulados; modo local o DEMO rotulado |

## Referencia funcional

Se estudió la información pública de Despachator para entender el alcance: gestión de expedientes, facturación, plazos, portal, IA y MCP. No se ha copiado código, texto, marca, imágenes ni diseño. Las diferencias buscadas:

- El plazo guarda día a día cómo se ha calculado y qué precepto se aplicó, y no cuenta hasta que un abogado lo confirma.
- Toda escritura pedida a la IA, también por MCP, pasa por una propuesta que confirma una persona.
- El aislamiento entre despachos lo impone PostgreSQL, no solo el código.

## Riesgos detectados y tratamiento

| Riesgo | Tratamiento |
|---|---|
| Mezclar datos de despachos | Cuatro barreras y pruebas automáticas ([arquitectura](ARCHITECTURE.md#aislamiento-entre-despachos)) |
| Calcular mal un plazo | Reglas citadas del BOE, traza, advertencias y confirmación obligatoria |
| IA que inventa o actúa sola | Citas a documento y página, propuestas pendientes, registro de actividad |
| Prometer cumplimiento fiscal | Registros encadenados preparados, sin declarar conformidad con VeriFactu |
| Hacer pasar simulaciones por integraciones | Rótulos DEMO, simulada o no configurada en la interfaz y en la API |

## Segunda auditoría: estado al retomar el proyecto

Tomada el 28 de diciembre de 2026 a las 21:28, antes de cambiar nada.

| Comprobación | Resultado |
|---|---|
| Rama y confirmaciones | `main`, sin ninguna confirmación. Todo el trabajo está sin confirmar y se ha conservado |
| Cambios guardados aparte | Ninguno |
| Migraciones | V1 a V5. Ninguna se ha reescrito; los cambios posteriores van en V6 |
| Serie de carga | En marcha desde las 21:09 (proceso 27508), contra la aplicación (proceso 8964) y su PostgreSQL embebido (proceso 30364, puerto 54329) |
| Últimos resultados heredados | 79 pruebas de servidor correctas antes de V5; 31 de navegador nunca ejecutadas juntas. Se dan por no válidos y se repiten |

Lo que se encontró al revisar y cómo quedó está en [SECURITY_REPORT.md](SECURITY_REPORT.md) y en [TEST_REPORT.md](TEST_REPORT.md).

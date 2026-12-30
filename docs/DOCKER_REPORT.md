# Informe de Docker

**Estado: COMPLETADO CON LIMITACIONES.** La imagen se construye, la composición arranca y todo lo de abajo se ha ejecutado de verdad el 29 de diciembre de 2026. El HTTPS se ha probado con un certificado propio. Falta un servidor con su dominio.

Entorno: Docker Desktop 4.103.0 (motor 29.10.2) en Windows 11, con 12 CPU y 1,9 GB de memoria para Docker, ampliados después a 8. Cada prueba usó su propio proyecto de Compose y sus propios volúmenes, desde una copia limpia de los archivos.

## Imagen

| Aspecto | Resultado |
|---|---|
| Primera construcción, con todas las descargas | 1 min 30 s |
| Después de cambiar código | Unos 20 s, gracias a la caché |
| Tamaño | 920 MB en disco. El `.jar` son 172 y OCR con sus dependencias, unos 83 |
| Usuario | 10001, sin capacidades y sin posibilidad de ganar privilegios |
| Escritura en `/app` | Denegada |
| Herramientas de compilación, claves o archivos `.env` dentro | Ninguno |
| Contraseñas en el historial de capas | Ninguna |
| PostgreSQL embebido, pruebas o arranque de desarrollo en el `.jar` | Ausentes |

### Análisis con Trivy 0.77.0

| | Primera imagen | Imagen final |
|---|---|---|
| Críticas | 0 | 0 |
| Altas | 2 | 0 |
| Medias | 141 | 97 |
| Bajas | 19 | 17 |
| **Con arreglo publicado** | **48** | **0** |
| En las dependencias de Java | 0 | 0 |
| Secretos | 0 | 0 |

Las 114 que quedan son 66 avisos distintos en paquetes de Ubuntu, sin arreglo publicado. No se han estudiado uno a uno. Reconstruya la imagen a menudo con `--no-cache`: así entran los parches nuevos.

### Imágenes de terceros

Analizadas igual, el 30 de diciembre de 2026. Son las últimas versiones publicadas:

| Imagen | Críticas | Altas | Con arreglo, a la espera de una imagen nueva | Exposición |
|---|---|---|---|---|
| PostgreSQL 17.12 | 2 | 114 | 66 | Red interna, sin Internet. Muchos avisos son de `gosu`, que solo actúa al arrancar |
| ClamAV 1.5.5 | 1 | 76 | 0 | Sin puerto publicado, pero recibe los archivos que se suben |
| Caddy 2.11.9 | 0 | 22 | 59 | **La única abierta a Internet.** Varios permiten dejarla sin servicio |
| Mailpit 1.35.1 | 0 | 3 | 12 | Solo en la demostración |
| RustFS 1.1.0 | 0 | 0 | 0 | Trivy no encontró avisos. Puede que no reconozca sus componentes |

Se ha contado, no se ha estudiado si cada aviso afecta a Folio. **Antes de abrir el servicio a Internet, compruebe si hay una versión nueva de Caddy** y repita el análisis.

## Funcionamiento

| Prueba | Resultado |
|---|---|
| Arranque con la base vacía | Seis migraciones aplicadas. Aplicación disponible en 10 a 18 s |
| [smoke.py](../tools/smoke.py) | 14 de 14 |
| Pruebas de navegador contra los contenedores, con correo por SMTP | 49 de 49 |
| Quitar y volver a crear todos los contenedores | El expediente y su documento siguen, idénticos |
| Copia y restauración en otro proyecto | 73 tablas sin diferencias ([detalle](BACKUP_RESTORE_REPORT.md)) |
| Composición de despliegue, sin la capa de demostración | Arranca vacía, con cookies `Secure` y sin datos ficticios |
| Alta del primer despacho y activación de su administrador | Correcta |

### Servicios reales

| Servicio | Qué se comprobó | Si se para |
|---|---|---|
| ClamAV 1.5.5 | Un documento limpio queda como «limpio». El archivo inofensivo EICAR, escondido en un DOCX, se rechaza | 503 y no se guarda nada |
| RustFS 1.1.0 (S3) | Guarda y devuelve lo mismo. El contenido no aparece en claro en su disco y sin credenciales responde 403 | 503 y no se registra el documento. El resto sigue |
| Mailpit 1.35.1 (SMTP) | Llegan el mensaje con su adjunto, las invitaciones y la recuperación de contraseña | La recuperación responde lo mismo exista o no la cuenta |
| PostgreSQL 17.12 | Papeles, políticas y permisos correctos | La aplicación deja de darse por disponible y se recupera sola |

### HTTPS

La capa [docker-compose.tls.yml](../deploy/docker-compose.tls.yml) pone Caddy 2.11.9 delante y la aplicación deja de publicar su puerto. Probado con `https://localhost`:

| Prueba | Resultado |
|---|---|
| Pruebas de navegador a través del proxy | 49 de 49 |
| Entrar por HTTP | Redirige a HTTPS |
| TLS 1.0 y 1.1 | Rechazados. 1.2 y 1.3, aceptados |
| Cookies y HSTS | `Secure` y activo |
| Falsear la IP con `X-Forwarded-For` o `Forwarded` | No funciona |

Con un dominio de verdad, Caddy pide el certificado a Let's Encrypt. Esa parte no se ha probado.

### Redes y puertos

- La base y los documentos no tienen salida a Internet. La aplicación sí, para la IA y el correo.
- Solo se publica el puerto de la aplicación, en `127.0.0.1`. La demostración añade el buzón, también local.
- Las métricas no se ven desde fuera del contenedor.

## Fallos que solo aparecieron al ejecutarlo

| Problema | Corrección |
|---|---|
| El propietario de la base era **superusuario** de PostgreSQL, y la aplicación conoce su contraseña | [init-db.sh](../deploy/init-db.sh) crea dos papeles sin privilegios. El superusuario se queda sin contraseña y no entra por red |
| Si el correo fallaba en el primer arranque, la aplicación se reiniciaba y **la activación del administrador no se enviaba nunca** | Sigue en marcha y lo reintenta en cada arranque. Lo vigila `ExternalServicesIT` |
| El alta del primer despacho no estaba documentada | En el [README](../README.md#con-docker) y en `.env.example` |
| 48 avisos del sistema base con arreglo ya publicado | La imagen aplica los parches al construirse |
| Con una `APP_SECRET_KEY` mal escrita, el error no decía qué pasaba | Mensaje claro, que no cita la clave |
| Los guiones de copia convertían las rutas en Git Bash | Corregido |
| Con el modo de proxy que recomendaba el README, cualquiera podía **falsear su IP** con la cabecera `Forwarded` y saltarse el límite de intentos de acceso | `FORWARD_HEADERS=native`, y Caddy retira esa cabecera. Cada medida basta por sí sola |
| El buscador tardaba 800 ms: PostgreSQL compilaba cada consulta | Desactivado en las conexiones de la aplicación ([detalle](STRESS_REPORT.md#el-buscador-era-12-veces-más-lento-en-docker)) |
| La aplicación podía escribir en todo su contenedor | Sistema de archivos de solo lectura, salvo datos y temporales |
| `smoke.py` perdía dos segundos por petición con `localhost` en Windows | Usa `127.0.0.1` |

Antes, revisando la configuración, se habían corregido otros ocho: imágenes de MinIO que ya no existen, versiones abiertas, una sola red, contenedores con privilegios de serie, paradas bruscas, salud que ignoraba la base, demostración mezclada con despliegue y claves en el contexto de construcción.

## Límites

- **Memoria:** 4 GB como mínimo y 8 para trabajar. Con 1,9 [se atasca con 60 personas](STRESS_REPORT.md#docker-se-quedaba-sin-memoria).
- **ClamAV tarda en volver:** mientras carga sus firmas, las subidas se rechazan con un aviso.
- Sin probar: certificado público, varias réplicas y un servidor Linux.
- **Las demás imágenes tienen avisos que Folio no puede corregir** (abajo).

Las órdenes están en el [README](../README.md#con-docker).

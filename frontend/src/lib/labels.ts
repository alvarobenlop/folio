type M = Record<string, string>
export const CLIENT_KIND: M = { PERSONA_FISICA: 'Persona física', PERSONA_JURIDICA: 'Persona jurídica', AUTONOMO: 'Autónomo' }
export const CLIENT_STATUS: M = { ACTIVO: 'Activo', INACTIVO: 'Inactivo', ARCHIVADO: 'Archivado' }
export const COMM: M = { EMAIL: 'Correo', TELEFONO: 'Teléfono', WHATSAPP: 'WhatsApp', PORTAL: 'Portal', POSTAL: 'Correo postal' }
export const CONTACT_KIND: M = { REPRESENTANTE: 'Representante', CONTACTO: 'Persona de contacto', PROFESIONAL: 'Profesional', EMPRESA_VINCULADA: 'Empresa vinculada' }
export const LEAD: M = { NUEVO: 'Nuevo', PENDIENTE_CONTACTAR: 'Pendiente de contactar', PRIMERA_CONSULTA: 'Primera consulta', REUNION_PROGRAMADA: 'Reunión programada', PRESUPUESTO_ENVIADO: 'Presupuesto enviado', PENDIENTE_ACEPTACION: 'Pendiente de aceptación', CONVERTIDO: 'Convertido', NO_INTERESADO: 'No interesado', CERRADO: 'Cerrado' }
export const PARTY: M = { CONTRARIO: 'Parte contraria', ABOGADO_CONTRARIO: 'Abogado contrario', PROCURADOR: 'Procurador', REPRESENTANTE: 'Representante', CODEMANDADO: 'Codemandado', PERITO: 'Perito', TESTIGO: 'Testigo', ORGANISMO: 'Organismo', OTRO: 'Otro' }
export const FEE: M = { FIJO: 'Precio cerrado', HORAS: 'Por horas', IGUALA: 'Iguala', CUOTA: 'Cuota de resultado' }
export const ACTIVITY: M = { LLAMADA: 'Llamada', REUNION: 'Reunión', CORREO: 'Mensaje', NOTIFICACION: 'Notificación', PRESENTACION: 'Presentación', RESOLUCION: 'Resolución', ESCRITO: 'Escrito', CONSULTA: 'Consulta', GESTION: 'Gestión', INTERNA: 'Nota interna' }
/** Incluye los tipos que solo crea el sistema. */
export const ACTIVITY_ALL: M = { ...ACTIVITY, CAMBIO_ESTADO: 'Cambio de estado', SISTEMA: 'Sistema' }
export const DOC: M = { CONTRATO: 'Contrato', DEMANDA: 'Demanda', CONTESTACION: 'Contestación', SENTENCIA: 'Sentencia', NOTIFICACION: 'Notificación', PODER: 'Poder', DOC_CLIENTE: 'Documentación del cliente', FACTURA: 'Factura', PRESUPUESTO: 'Presupuesto', ESCRITO: 'Escrito', PRUEBA: 'Prueba', OTRO: 'Otro' }
export const VISIBILITY: M = { INTERNO: 'Interno', COMPARTIDO: 'Compartido con el cliente', RESTRINGIDO: 'Restringido' }
export const DOC_SOURCE: M = { SUBIDA: 'Subido por el despacho', PORTAL: 'Aportado por el cliente', GENERADO: 'Generado en Folio', NOTIFICACION: 'Notificación importada' }
export const TEXT_STATUS: M = { PENDIENTE: 'Pendiente de leer', PROCESANDO: 'Leyendo el texto', COMPLETADO: 'Texto disponible', SIN_TEXTO: 'Sin texto', ERROR: 'No se pudo leer' }
export const DEADLINE: M = { PROPUESTO: 'Sin confirmar', CONFIRMADO: 'Confirmado', CUMPLIDO: 'Cumplido', CANCELADO: 'Cancelado', VENCIDO: 'Vencido' }
export const UNIT: M = { DIAS_HABILES: 'días hábiles', DIAS_NATURALES: 'días naturales', MESES: 'meses', ANIOS: 'años' }
export const JURISDICTION: M = { CIVIL: 'Civil', PENAL: 'Penal', LABORAL: 'Laboral', CONTENCIOSO: 'Contencioso-administrativo', ADMINISTRATIVO: 'Administrativo' }
export const RECEIPT: M = { DIRECTA: 'Entrega directa', LEXNET_ACCESO: 'LexNET, con acceso al contenido', LEXNET_SIN_ACCESO: 'LexNET, sin acceso (se indica la puesta a disposición)', PROCURADORES: 'Por medio del Colegio de Procuradores' }
export const TASK: M = { PENDIENTE: 'Pendiente', EN_CURSO: 'En curso', EN_REVISION: 'En revisión', BLOQUEADA: 'Bloqueada', COMPLETADA: 'Completada', CANCELADA: 'Cancelada' }
export const PRIORITY: M = { URGENTE: 'Urgente', ALTA: 'Alta', MEDIA: 'Media', BAJA: 'Baja' }
export const APPOINTMENT: M = { SENALAMIENTO: 'Señalamiento', VISTA: 'Vista', REUNION: 'Reunión', LLAMADA: 'Llamada', PRESENTACION: 'Presentación', OTRO: 'Otro' }
export const APPOINTMENT_STATUS: M = { PROGRAMADA: 'Programada', REALIZADA: 'Realizada', CANCELADA: 'Cancelada' }
export const BUDGET: M = { BORRADOR: 'Borrador', ENVIADO: 'Enviado', ACEPTADO: 'Aceptado', RECHAZADO: 'Rechazado', CADUCADO: 'Caducado' }
export const INVOICE: M = { BORRADOR: 'Borrador', EMITIDA: 'Emitida', PARCIAL: 'Cobro parcial', PAGADA: 'Pagada', RECTIFICADA: 'Rectificada' }
export const PAYMENT: M = { TRANSFERENCIA: 'Transferencia', EFECTIVO: 'Efectivo', TARJETA: 'Tarjeta', DOMICILIACION: 'Domiciliación', OTRO: 'Otro' }
export const LINE: M = { HONORARIOS: 'Honorarios', GASTO: 'Gasto repercutido', SUPLIDO: 'Suplido' }
export const EXPENSE: M = { TASA: 'Tasa', DESPLAZAMIENTO: 'Desplazamiento', NOTARIO: 'Notario', PROCURADOR: 'Procurador', PERITO: 'Perito', OTRO: 'Otro' }
export const TREATMENT: M = { GASTO: 'Gasto repercutible (con IVA)', SUPLIDO: 'Suplido (sin IVA)' }
export const PERIOD: M = { MENSUAL: 'Mensual', TRIMESTRAL: 'Trimestral', ANUAL: 'Anual' }
export const MOVEMENT: M = { COBRO: 'Entrega del cliente', APLICACION_FACTURA: 'Aplicada a factura', APLICACION_SUPLIDO: 'Aplicada a suplido', DEVOLUCION: 'Devuelta al cliente' }
export const LETTER: M = { BORRADOR: 'Borrador', PENDIENTE_FIRMA: 'Pendiente de firma', FIRMADA: 'Firmada', RECHAZADA: 'Rechazada' }
export const CHANNEL: M = { EMAIL: 'Correo', WHATSAPP: 'WhatsApp', PORTAL: 'Portal del cliente', INTERNO: 'Interno' }
export const MESSAGE: M = { BORRADOR: 'Borrador', ENVIADO: 'Enviado', SIMULADO: 'Envío simulado', RECIBIDO: 'Recibido', ERROR: 'No enviado' }
export const DRAFT: M = { COMUNICACION: 'Comunicación al cliente', REQUERIMIENTO: 'Requerimiento', ESCRITO_TRAMITE: 'Escrito de trámite', INFORME: 'Informe interno' }
export const DRAFT_STATUS: M = { BORRADOR: 'Borrador', APROBADO: 'Aprobado', DESCARTADO: 'Descartado' }
export const AI_ACTION: M = { PENDIENTE: 'Pendiente', EJECUTADA: 'Hecha', RECHAZADA: 'Rechazada', CADUCADA: 'Caducada', ERROR: 'Con error' }
export const PROVIDER: M = { LOCAL: 'Motor local', ANTHROPIC: 'Claude (Anthropic)', OPENAI: 'OpenAI o compatible', CLIENTE_MCP: 'Cliente MCP', '-': '' }
export const AI_REQUEST: M = { CONSULTA: 'Consulta', ACCION: 'Acción confirmada', ANALISIS_DOCUMENTO: 'Análisis de documento', RESUMEN_EXPEDIENTE: 'Resumen de expediente', BORRADOR: 'Borrador', HERRAMIENTA: 'Herramienta' }
export const FINDING: M = { nig: 'NIG', procedimiento: 'Procedimiento', organo: 'Órgano judicial', parte_demandante: 'Demandante', parte_demandada: 'Demandada', abogado: 'Abogado', procurador: 'Procurador', fecha_resolucion: 'Fecha de la resolución', fecha: 'Fecha', importe: 'Importe', nif: 'NIF' }
export const CONFLICT: M = { SIN_COINCIDENCIAS: 'Sin coincidencias', PENDIENTE: 'Pendiente de decisión', AUTORIZADO: 'Autorizado', RECHAZADO: 'Rechazado' }
export const CATEGORY: M = { PREVIO: 'Previo', ABIERTO: 'Abierto', CERRADO: 'Cerrado' }
export const ORIGIN: M = { WEB: 'Aplicación', IA: 'Asistente de IA', ASISTENTE: 'Asistente de IA', MCP: 'Cliente MCP', AUTOMATIZACION: 'Automatización', SISTEMA: 'Sistema', NOTIFICACION: 'Notificación', MANUAL: 'Manual', CALCULADORA: 'Calculadora de plazos' }
export const AUDIT: M = { ACEPTAR: 'Aceptación', RECHAZAR: 'Rechazo', FIRMAR: 'Firma', ARCHIVAR: 'Archivo', DEJAR_DE_COMPARTIR: 'Deja de compartirse', VISUALIZAR: 'Visualización', CREAR: 'Alta', MODIFICAR: 'Cambio', ELIMINAR: 'A la papelera', CONFIGURACION: 'Configuración', IMPORTAR: 'Importación', EXPORTAR: 'Exportación', REIDENTIFICAR: 'Reidentificación', ENVIAR: 'Envío', DESCARTAR: 'Descarte', CONFIRMAR: 'Confirmación', CAMBIO_PERMISOS: 'Cambio de permisos', CAMBIO_ESTADO: 'Cambio de estado', SUBIR: 'Subida', ROTAR: 'Renovación de token', REVOCAR: 'Revocación', RECUPERAR: 'Recuperación', RECTIFICAR: 'Rectificación', PERMISOS: 'Permisos', NUEVA_VERSION: 'Nueva versión', MOVIMIENTO: 'Movimiento de provisión', INVITAR: 'Invitación', ENVIAR_FIRMA: 'Envío a firma', EMITIR: 'Emisión', ELIMINAR_DEFINITIVO: 'Borrado definitivo', DESHACER: 'Importación deshecha', DECIDIR_CONFLICTO: 'Decisión de conflicto', CUMPLIR: 'Cumplimiento', CONVERTIR: 'Conversión', COMPROBAR_CONFLICTO: 'Comprobación de conflicto', COBRAR: 'Cobro', CANCELAR: 'Cancelación', APROBAR: 'Aprobación', DESCARGAR: 'Descarga', COMPARTIR: 'Compartir' }
export const options = (m: M): [string, string][] => Object.entries(m)
import { sentence } from './format'
export { sentence }
export const ENTITY: M = { CLIENTE: 'Cliente', CONTACTO: 'Contacto', POTENCIAL: 'Potencial cliente', EXPEDIENTE: 'Expediente', ACTUACION: 'Actuación', DOCUMENTO: 'Documento', PLAZO: 'Plazo', CITA: 'Cita', TAREA: 'Tarea', PRESUPUESTO: 'Presupuesto', HOJA_ENCARGO: 'Hoja de encargo', FACTURA: 'Factura', GASTO: 'Gasto', HORAS: 'Horas', PROVISION: 'Provisión', MENSAJE: 'Mensaje', CONFLICTO: 'Conflicto', AUTOMATIZACION: 'Automatización', USUARIO: 'Usuario', ROL: 'Rol', DESPACHO: 'Despacho' }
export const ACCESS: M = { ACCESO: 'Acceso', ACCESO_PENDIENTE_MFA: 'Contraseña correcta, falta el segundo paso', CAMBIO_DESPACHO: 'Cambio de despacho', CIERRE_SESION: 'Cierre de sesión', CONTRASENA_CAMBIADA: 'Contraseña cambiada', CONTRASENA_RESTABLECIDA: 'Contraseña restablecida', CUENTA_ACTIVADA: 'Cuenta activada', CUENTA_BLOQUEADA: 'Cuenta bloqueada', INVITACION: 'Invitación', MFA: 'Segundo paso', MFA_ACTIVADA: 'Dos pasos activada', MFA_DESACTIVADA: 'Dos pasos desactivada' }
/** «1 mes», «20 días hábiles». */
export const span = (n: number, unit: string) => `${n} ${n === 1 ? ({ DIAS_HABILES: 'día hábil', DIAS_NATURALES: 'día natural', MESES: 'mes', ANIOS: 'año' } as M)[unit] : UNIT[unit]}`
/** Tipos que reconoce el lector de documentos. Un modelo de IA puede devolver otros: se muestran como texto normal. */
const READ_AS: M = { DILIGENCIA_ORDENACION: 'Diligencia de ordenación', CEDULA: 'Cédula', CONTESTACION: 'Contestación', DOC_CLIENTE: 'Documentación del cliente' }
export const readAs = (t: string) => READ_AS[t] ?? (t === t.toUpperCase() ? sentence(t) : t)

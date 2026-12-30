package es.folio.common;

import java.util.LinkedHashMap;
import java.util.Map;

/** Nombres visibles de los códigos guardados, para textos que se componen dentro de una consulta SQL. */
public final class Labels {
    private Labels() {}

    public static final Map<String, String> PARTY = of("CONTRARIO", "Parte contraria", "ABOGADO_CONTRARIO", "Abogado contrario", "PROCURADOR", "Procurador", "REPRESENTANTE", "Representante", "CODEMANDADO", "Codemandado", "PERITO", "Perito", "TESTIGO", "Testigo", "ORGANISMO", "Organismo", "OTRO", "Otro interviniente");
    public static final Map<String, String> ACTIVITY = of("LLAMADA", "Llamada", "REUNION", "Reunión", "CORREO", "Mensaje", "NOTIFICACION", "Notificación", "PRESENTACION", "Presentación", "RESOLUCION", "Resolución", "ESCRITO", "Escrito", "CONSULTA", "Consulta", "GESTION", "Gestión", "INTERNA", "Nota interna", "CAMBIO_ESTADO", "Cambio de estado", "SISTEMA", "Sistema");
    public static final Map<String, String> LEAD = of("NUEVO", "Nuevo", "PENDIENTE_CONTACTAR", "Pendiente de contactar", "PRIMERA_CONSULTA", "Primera consulta", "REUNION_PROGRAMADA", "Reunión programada", "PRESUPUESTO_ENVIADO", "Presupuesto enviado", "PENDIENTE_ACEPTACION", "Pendiente de aceptación", "CONVERTIDO", "Convertido", "NO_INTERESADO", "No interesado", "CERRADO", "Cerrado");
    public static final Map<String, String> EXPENSE = of("TASA", "Tasas", "DESPLAZAMIENTO", "Desplazamientos", "NOTARIO", "Notarios", "PROCURADOR", "Procuradores", "PERITO", "Peritos", "OTRO", "Otros gastos");
    public static final Map<String, String> BUDGET = of("BORRADOR", "Borrador", "ENVIADO", "Enviado", "ACEPTADO", "Aceptado", "RECHAZADO", "Rechazado", "CADUCADO", "Caducado");

    /** Expresión CASE. Solo admite columnas y etiquetas escritas en el código: nunca datos de una petición. */
    public static String sql(String column, Map<String, String> labels) {
        StringBuilder s = new StringBuilder("(case ").append(column);
        labels.forEach((k, v) -> s.append(" when '").append(k).append("' then '").append(v).append('\''));
        return s.append(" else ").append(column).append(" end)").toString();
    }

    private static Map<String, String> of(String... pairs) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return m;
    }
}

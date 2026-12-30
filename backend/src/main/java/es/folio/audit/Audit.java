package es.folio.audit;

import es.folio.common.BaseEntity;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.security.Auth;
import es.folio.security.CurrentUser;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.temporal.Temporal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Registro de auditoría de solo inserción, en la misma transacción que la operación auditada. */
@Service
@RequiredArgsConstructor
public class Audit {
    private final Db db;

    public void log(String action, String entityType, UUID entityId, String summary) {
        log(action, entityType, entityId, summary, null);
    }

    public void log(String action, String entityType, UUID entityId, String summary, Map<String, ?> changes) {
        CurrentUser u = Auth.find().orElse(null);
        db.run("""
                insert into audit_log (user_id, user_name, action, entity_type, entity_id, summary, changes, origin, ip)
                values (:uid, :name, :action, :type, :id, :summary, :changes::jsonb, :origin, :ip)""",
                "uid", u == null ? null : u.userId(), "name", u == null ? "Sistema" : u.fullName(), "action", action, "type", entityType, "id", entityId,
                "summary", summary, "changes", changes == null || changes.isEmpty() ? null : Json.write(changes),
                "origin", u == null ? "SISTEMA" : u.origin(), "ip", u == null ? null : u.ip());
    }

    /** Copia de los campos simples de una entidad, para calcular qué cambió. */
    public static Map<String, Object> snapshot(BaseEntity e) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Field f : e.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(e);
                if (v == null || v instanceof String || v instanceof Number || v instanceof Boolean || v instanceof UUID || v instanceof Temporal || v instanceof Enum<?>) m.put(f.getName(), v);
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
        return m;
    }

    public static Map<String, Object> diff(Map<String, Object> before, BaseEntity after) {
        Map<String, Object> out = new LinkedHashMap<>();
        snapshot(after).forEach((k, v) -> {
            Object b = before.get(k);
            boolean same = b instanceof BigDecimal x && v instanceof BigDecimal y ? x.compareTo(y) == 0 : Objects.equals(b, v);
            if (!same) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("antes", b == null ? null : b.toString());
                d.put("despues", v == null ? null : v.toString());
                out.put(k, d);
            }
        });
        return out;
    }
}

package es.folio.common;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Acceso SQL para lecturas y escrituras sencillas. Siempre con parámetros con nombre. */
@Component
@RequiredArgsConstructor
public class Db {
    private final NamedParameterJdbcTemplate jdbc;

    /** Parámetros a partir de pares nombre-valor. Las colecciones de texto se envían como text[]. */
    public static Map<String, Object> p(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], bind(kv[i + 1]));
        return m;
    }

    static Object bind(Object v) {
        if (v instanceof java.time.Instant i) return i.atOffset(java.time.ZoneOffset.UTC);
        if (v instanceof Enum<?> e) return e.name();
        return v;
    }

    /** Convierte una colección en literal de array de PostgreSQL para usar como :param::text[] */
    public static String array(Collection<?> items) {
        StringBuilder sb = new StringBuilder("{");
        for (Object o : items) {
            if (sb.length() > 1) sb.append(',');
            sb.append('"').append(String.valueOf(o).replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }
        return sb.append('}').toString();
    }

    public <T> List<T> list(Class<T> type, String sql, Object... kv) {
        return jdbc.query(sql, p(kv), Rows.of(type));
    }

    public <T> Optional<T> one(Class<T> type, String sql, Object... kv) {
        return jdbc.query(sql, p(kv), Rows.of(type)).stream().filter(java.util.Objects::nonNull).findFirst();
    }

    public List<Map<String, Object>> maps(String sql, Object... kv) {
        return jdbc.query(sql, p(kv), (rs, i) -> {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            var md = rs.getMetaData();
            for (int c = 1; c <= md.getColumnCount(); c++) {
                Object v = rs.getObject(c);
                if (v instanceof java.sql.Timestamp t) v = t.toInstant();
                else if (v instanceof java.sql.Date d) v = d.toLocalDate();
                else if (v instanceof java.sql.Array a) v = List.of((Object[]) a.getArray());
                else if ("jsonb".equals(md.getColumnTypeName(c)) && v != null) v = Json.read(v.toString());
                row.put(camel(md.getColumnLabel(c)), v);
            }
            return row;
        });
    }

    private static String camel(String s) {
        StringBuilder b = new StringBuilder();
        boolean up = false;
        for (char ch : s.toCharArray()) {
            if (ch == '_') up = true;
            else {
                b.append(up ? Character.toUpperCase(ch) : ch);
                up = false;
            }
        }
        return b.toString();
    }

    public int run(String sql, Object... kv) {
        return jdbc.update(sql, p(kv));
    }

    /** INSERT ... RETURNING id */
    public UUID insert(String sql, Object... kv) {
        return jdbc.queryForObject(sql + " returning id", p(kv), UUID.class);
    }

    public long count(String sql, Object... kv) {
        Long n = jdbc.queryForObject(sql, p(kv), Long.class);
        return n == null ? 0 : n;
    }

    public void batch(String sql, List<Map<String, Object>> rows) {
        if (!rows.isEmpty()) jdbc.batchUpdate(sql, rows.toArray(Map[]::new));
    }

    public Query query(String select, String from) {
        return new Query(select, from);
    }

    /** Listado con filtros opcionales, orden por lista blanca y paginación. */
    public final class Query {
        private final String select;
        private final String from;
        private final List<String> where = new ArrayList<>();
        private final Map<String, Object> params = new HashMap<>();
        private String order = "";

        private Query(String select, String from) {
            this.select = select;
            this.from = from;
        }

        /** Añade la condición solo si el valor viene informado. */
        public Query eq(String condition, String name, Object value) {
            if (value == null || value instanceof String s && s.isBlank()) return this;
            where.add(condition);
            params.put(name, bind(value));
            return this;
        }

        public Query where(String condition, Object... kv) {
            where.add(condition);
            params.putAll(p(kv));
            return this;
        }

        public Query when(boolean active, String condition, Object... kv) {
            return active ? where(condition, kv) : this;
        }

        /** Búsqueda por palabras sobre la columna normalizada (índice trigram). */
        public Query search(String column, String text) {
            if (text == null || text.isBlank()) return this;
            int i = 0;
            for (String w : text.trim().split("\\s+")) {
                String name = "q" + i++;
                where.add(column + " like '%' || f_norm(:" + name + ") || '%'");
                params.put(name, w.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"));
                if (i == 6) break;
            }
            return this;
        }

        public Query order(String requested, Map<String, String> allowed, String fallback) {
            String dir = "";
            String key = requested;
            if (requested != null && requested.startsWith("-")) {
                key = requested.substring(1);
                dir = " desc";
            }
            String col = key == null ? null : allowed.get(key);
            order = " order by " + (col == null ? fallback : col + dir + " nulls last, " + fallback);
            return this;
        }

        private String tail() {
            return " from " + from + (where.isEmpty() ? "" : " where " + String.join(" and ", where));
        }

        public <T> List<T> list(Class<T> type, int limit) {
            params.put("lim", limit);
            return jdbc.query("select " + select + tail() + order + " limit :lim", params, Rows.of(type));
        }

        public <T> Page<T> page(Class<T> type, int page, int size) {
            int s = Math.clamp(size, 1, 200);
            int pg = Math.max(page, 0);
            Long total = jdbc.queryForObject("select count(*)" + tail(), params, Long.class);
            params.put("lim", s);
            params.put("off", (long) pg * s);
            List<T> items = total == null || total == 0 ? List.of()
                    : jdbc.query("select " + select + tail() + order + " limit :lim offset :off", params, Rows.of(type));
            return new Page<>(items, total == null ? 0 : total, pg, s);
        }
    }
}

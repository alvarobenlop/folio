package es.folio.common;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.JsonNode;

/** Proyección de filas a records: snake_case → camelCase, con soporte de arrays, jsonb e instantes de PostgreSQL. */
public final class Rows {
    private static final Map<Class<?>, RowMapper<?>> CACHE = new ConcurrentHashMap<>();

    private Rows() {}

    @SuppressWarnings("unchecked")
    public static <T> RowMapper<T> of(Class<T> type) {
        return (RowMapper<T>) CACHE.computeIfAbsent(type, Rows::build);
    }

    private static <T> RowMapper<T> build(Class<T> type) {
        if (!type.isRecord()) return (rs, i) -> type.cast(read(rs, 1, type));
        RecordComponent[] parts = type.getRecordComponents();
        String[] cols = Arrays.stream(parts).map(p -> p.getName().replaceAll("([A-Z])", "_$1").toLowerCase()).toArray(String[]::new);
        try {
            Constructor<T> ctor = type.getDeclaredConstructor(Arrays.stream(parts).map(RecordComponent::getType).toArray(Class[]::new));
            ctor.setAccessible(true);
            return (rs, i) -> {
                Object[] args = new Object[parts.length];
                for (int k = 0; k < parts.length; k++) args[k] = read(rs, rs.findColumn(cols[k]), parts[k].getType());
                try {
                    return ctor.newInstance(args);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("No se pudo proyectar " + type.getSimpleName(), e);
                }
            };
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object read(ResultSet rs, int c, Class<?> t) throws SQLException {
        if (t == String.class) return rs.getString(c);
        if (t == UUID.class) return rs.getObject(c, UUID.class);
        if (t == LocalDate.class) return rs.getObject(c, LocalDate.class);
        if (t == Instant.class) {
            OffsetDateTime o = rs.getObject(c, OffsetDateTime.class);
            return o == null ? null : o.toInstant();
        }
        if (t == boolean.class) return rs.getBoolean(c);
        if (t == int.class) return rs.getInt(c);
        if (t == long.class) return rs.getLong(c);
        if (t == double.class) return rs.getDouble(c);
        if (t == List.class) {
            Array a = rs.getArray(c);
            return a == null ? List.of() : List.of((Object[]) a.getArray());
        }
        if (t == JsonNode.class) {
            String s = rs.getString(c);
            return s == null ? null : Json.read(s);
        }
        return rs.getObject(c, t);
    }
}

package es.folio.common;

import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class Json {
    public static final JsonMapper MAPPER = JsonMapper.builder().build();

    private Json() {}

    public static String write(Object o) {
        return MAPPER.writeValueAsString(o);
    }

    public static JsonNode read(String s) {
        return MAPPER.readTree(s);
    }

    public static <T> T convert(Object o, Class<T> t) {
        return MAPPER.convertValue(o, t);
    }

    public static Map<String, Object> map(Object o) {
        return MAPPER.convertValue(o, new TypeReference<>() {});
    }
}

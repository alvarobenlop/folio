package es.folio.ai;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** Contrato común de los proveedores de IA. El resto de la aplicación no conoce ningún SDK. */
public interface AiProvider {
    record Turn(boolean user, String text) {}
    record ToolSpec(String name, String description, Map<String, Object> schema) {}
    /** tools vacío: respuesta directa sin herramientas. */
    record Request(String system, List<Turn> history, String message, List<ToolSpec> tools) {}
    record Reply(String text, Integer inputTokens, Integer outputTokens) {}

    String name();

    String model();

    /** true si el texto sale del servidor. */
    boolean external();

    boolean available();

    /** Resuelve las llamadas a herramientas con runTool(nombre, argumentos) y devuelve la respuesta final. */
    Reply complete(Request request, BiFunction<String, Map<String, Object>, String> runTool);
}

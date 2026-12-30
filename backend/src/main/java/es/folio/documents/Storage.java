package es.folio.documents;

/** Almacén privado de archivos. Nunca expone rutas ni enlaces públicos. */
public interface Storage {
    void put(String key, byte[] content);

    byte[] get(String key);

    void delete(String key);
}

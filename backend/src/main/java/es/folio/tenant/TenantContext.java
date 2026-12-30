package es.folio.tenant;

import java.util.UUID;
import java.util.function.Supplier;

/** Despacho y usuario en curso. Se traslada a PostgreSQL en cada conexión y activa las políticas RLS. */
public final class TenantContext {
    public record Scope(UUID orgId, UUID userId, boolean system) {}

    private static final Scope NONE = new Scope(null, null, false);
    private static final ThreadLocal<Scope> CURRENT = ThreadLocal.withInitial(() -> NONE);

    private TenantContext() {}

    public static Scope get() {
        return CURRENT.get();
    }

    public static void set(UUID orgId, UUID userId) {
        CURRENT.set(new Scope(orgId, userId, false));
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static <T> T call(Scope scope, Supplier<T> work) {
        Scope previous = CURRENT.get();
        CURRENT.set(scope);
        try {
            return work.get();
        } finally {
            CURRENT.set(previous);
        }
    }
}

package es.folio.tenant;

import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ejecuta trabajo en otro ámbito dentro de una transacción nueva. La transacción nueva es
 * imprescindible: el ámbito se fija al tomar la conexión, no se puede cambiar a mitad de una.
 */
@Component
public class TenantRunner {
    private final TransactionTemplate tx;

    public TenantRunner(PlatformTransactionManager manager) {
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Autenticación y tareas de plataforma: sin filtro por despacho. Uso restringido a esos casos. */
    public <T> T asSystem(Supplier<T> work) {
        return TenantContext.call(new TenantContext.Scope(null, null, true), () -> tx.execute(s -> work.get()));
    }

    public <T> T inOrg(UUID orgId, UUID userId, Supplier<T> work) {
        return TenantContext.call(new TenantContext.Scope(orgId, userId, false), () -> tx.execute(s -> work.get()));
    }

    public void runInOrg(UUID orgId, UUID userId, Runnable work) {
        inOrg(orgId, userId, () -> {
            work.run();
            return null;
        });
    }
}

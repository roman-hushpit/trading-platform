package ua.rhushpit.trading.shared.data;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdvisoryLockManager {
    private final EntityManager entityManager;

    public AdvisoryLockManager(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * Acquires a blocking, transaction-scoped PostgreSQL advisory lock scoped to a specific namespace.
     *
     * <p>Using a two-part {@code (namespace, key)} identifier isolates lock keys between distinct
     * application domains so identical entity keys in different domains do not contend.
     *
     * @param namespace the domain namespace separating this lock space from other features
     * @param key the application-defined 32-bit identifier within the given namespace
     * @throws org.springframework.transaction.IllegalTransactionStateException if no active transaction exists
     * @throws jakarta.persistence.PersistenceException if lock acquisition fails or times out
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void acquireTransactionLock(LockNamespace namespace, int key) {
        entityManager
                .createNativeQuery("SELECT pg_advisory_xact_lock(:namespace, :key)")
                .setParameter("namespace", namespace.getId())
                .setParameter("key", key)
                .getSingleResult();
    }
}

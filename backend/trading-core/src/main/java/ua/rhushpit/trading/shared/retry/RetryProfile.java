package ua.rhushpit.trading.shared.retry;

import java.util.List;
import lombok.Getter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@Getter
public enum RetryProfile {
    LEDGER_POSTING(List.of(
            ObjectOptimisticLockingFailureException.class,
            DataIntegrityViolationException.class,
            PessimisticLockingFailureException.class));

    private final List<Class<? extends Throwable>> includes;

    RetryProfile(List<Class<? extends Throwable>> includes) {
        this.includes = includes;
    }
}

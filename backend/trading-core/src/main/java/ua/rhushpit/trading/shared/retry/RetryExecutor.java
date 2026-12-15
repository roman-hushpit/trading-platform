package ua.rhushpit.trading.shared.retry;

import java.util.function.Supplier;

public interface RetryExecutor {
    <T> T execute(RetryProfile profile, Supplier<T> operation);
}

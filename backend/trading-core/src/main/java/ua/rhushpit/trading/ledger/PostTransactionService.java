package ua.rhushpit.trading.ledger;

import ua.rhushpit.trading.ledger.exception.LedgerException;

public interface PostTransactionService {

    /**
     * Post financial transaction in dedicated DB transaction. Retry in case of failure,
     * must not be called inside an existing transaction;
     * owns its transaction and retries on optimistic-lock/unique conflicts.
     * @param command post transaction command
     * @return posting result
     * @throws LedgerException if can not post transaction
     * @throws IllegalStateException if called inside an active transaction
     */
    PostingResult post(PostTransactionCommand command);

    /**
     * Requires an active transaction (IllegalTransactionStateException otherwise); no retry;
     * exceptions propagate unwrapped and mark the caller's transaction rollback-only; the caller owns retry.
     *
     * @param command post transaction command
     * @return posting result
     * @throws LedgerException if can not post transaction
     */
    PostingResult postInCurrentTransaction(PostTransactionCommand command);
}

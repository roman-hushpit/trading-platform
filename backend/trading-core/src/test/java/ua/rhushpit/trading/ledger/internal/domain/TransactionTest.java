package ua.rhushpit.trading.ledger.internal.domain;

import java.util.List;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import ua.rhushpit.trading.ledger.exception.UnbalancedTransactionException;

class TransactionTest {

    private static final String AAPL_ASSET_CODE = "AAPL";
    private static final String USD_ASSET_CODE = "USD";
    private static final long DEFAULT_BALANCE = 0L;

    @Test
    void shouldCreateValidTransaction() {
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobAaplHold = buildAccount(AAPL_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);
        Entry debitAapl = buildEntry(bobAapl, Direction.DEBIT, 100L, Entry.Type.HOLD);
        Entry creditAaplHold = buildEntry(bobAaplHold, Direction.CREDIT, 100L, Entry.Type.HOLD);

        Assertions.assertThatNoException()
                .isThrownBy(() -> new Transaction(
                        "ref", Transaction.TransactionType.ORDER_HOLD, List.of(debitAapl, creditAaplHold)));
    }

    @Test
    void shouldBuildTradeTransactionsWithMultipleAccountsAndEntries() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account feesUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.FEES, Direction.CREDIT);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, Entry.Type.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, Entry.Type.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, Entry.Type.FEE);
        Entry creditEntryFeesUsd = buildEntry(feesUsd, Direction.CREDIT, 100L, Entry.Type.FEE);
        Entry debitBobHoldAaplEntry = buildEntry(bobHoldAapl, Direction.DEBIT, 10L, Entry.Type.SHARES_DELIVERY);
        Entry creditAliceAaplEntry = buildEntry(aliceAapl, Direction.CREDIT, 10L, Entry.Type.SHARES_DELIVERY);

        Assertions.assertThatNoException()
                .isThrownBy(() -> new Transaction(
                        "ref",
                        Transaction.TransactionType.TRADE,
                        List.of(
                                tradePaymentDebitAliceHold,
                                tradeProceedCreditBobUsd,
                                debitAliceHoldUsdFee,
                                creditEntryFeesUsd,
                                debitBobHoldAaplEntry,
                                creditAliceAaplEntry)));
    }

    @Test
    void shouldFailWhenAssetIsNotBought() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);
        Account bobUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account feesUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.FEES, Direction.CREDIT);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, Entry.Type.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, Entry.Type.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, Entry.Type.FEE);
        Entry creditEntryFeesUsd = buildEntry(feesUsd, Direction.CREDIT, 100L, Entry.Type.FEE);
        Entry debitBobHoldAaplEntry = buildEntry(bobHoldAapl, Direction.DEBIT, 10L, Entry.Type.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        Transaction.TransactionType.TRADE,
                        List.of(
                                tradePaymentDebitAliceHold,
                                tradeProceedCreditBobUsd,
                                debitAliceHoldUsdFee,
                                creditEntryFeesUsd,
                                debitBobHoldAaplEntry)))
                .withMessage("Debit and credit must be equal");
    }

    @Test
    void shouldFailTransactionsWhenAssetsDoesNotMatch() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account feesUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.FEES, Direction.CREDIT);
        Account bobHoldUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, Entry.Type.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, Entry.Type.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, Entry.Type.FEE);
        Entry creditEntryFeesUsd = buildEntry(feesUsd, Direction.CREDIT, 100L, Entry.Type.FEE);
        Entry debitBobHoldUsd = buildEntry(bobHoldUsd, Direction.DEBIT, 10L, Entry.Type.SHARES_DELIVERY);
        Entry creditAliceAapl = buildEntry(aliceAapl, Direction.CREDIT, 10L, Entry.Type.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        Transaction.TransactionType.TRADE,
                        List.of(
                                tradePaymentDebitAliceHold,
                                tradeProceedCreditBobUsd,
                                debitAliceHoldUsdFee,
                                creditEntryFeesUsd,
                                debitBobHoldUsd,
                                creditAliceAapl)))
                .withMessage("Debit and credit must be equal");
    }

    @Test
    void shouldFailWhenBalancedMatchedByNumberButDifferByAsset() {
        Account bobUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);

        Account aliceUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);

        Entry debitBobUsd = buildEntry(bobUsd, Direction.DEBIT, 100L, Entry.Type.TRADE_PAYMENT);
        Entry creditAliceUsd = buildEntry(aliceUsd, Direction.CREDIT, 50L, Entry.Type.TRADE_PROCEEDS);

        Entry creditBobAapl = buildEntry(bobAapl, Direction.CREDIT, 100L, Entry.Type.SHARES_DELIVERY);
        Entry debitAliceAapl = buildEntry(aliceAapl, Direction.DEBIT, 50L, Entry.Type.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        Transaction.TransactionType.TRADE,
                        List.of(debitBobUsd, creditAliceUsd, creditBobAapl, debitAliceAapl)))
                .withMessage("Debit and credit must be equal");
    }

    @Test
    void shouldFailTransactionWhenNotBalancedEntries() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobUsd = buildAccount(USD_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, Entry.Type.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, Entry.Type.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, Entry.Type.FEE);
        Entry debitBobHoldAaplEntry = buildEntry(bobHoldAapl, Direction.DEBIT, 10L, Entry.Type.SHARES_DELIVERY);
        Entry creditAliceAaplEntry = buildEntry(aliceAapl, Direction.CREDIT, 10L, Entry.Type.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        Transaction.TransactionType.TRADE,
                        List.of(
                                tradePaymentDebitAliceHold,
                                tradeProceedCreditBobUsd,
                                debitAliceHoldUsdFee,
                                debitBobHoldAaplEntry,
                                creditAliceAaplEntry)))
                .withMessage("Debit and credit must be equal");
    }

    @Test
    void shouldFailWhenOneOfAmountIsZero() {
        Account bobAaplCreditAccount = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Account bobAaplCreditHoldAccount = buildAccount(AAPL_ASSET_CODE, Account.Purpose.HOLD, Direction.CREDIT);
        Entry debitAapl = buildEntry(bobAaplCreditAccount, Direction.DEBIT, 0L, Entry.Type.HOLD);
        Entry creditAapl = buildEntry(bobAaplCreditHoldAccount, Direction.CREDIT, 100L, Entry.Type.HOLD);
        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() ->
                        new Transaction("ref", Transaction.TransactionType.ORDER_HOLD, List.of(debitAapl, creditAapl)))
                .withMessage("Amount must be greater than 0");
    }

    @Test
    void shouldFailWhenOnlyOneEntry() {
        Account bobAaplCreditAccount = buildAccount(AAPL_ASSET_CODE, Account.Purpose.USER, Direction.CREDIT);
        Entry debitAapl = buildEntry(bobAaplCreditAccount, Direction.DEBIT, 100L, Entry.Type.HOLD);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction("ref", Transaction.TransactionType.ORDER_HOLD, List.of(debitAapl)))
                .withMessage("Entries must not be empty and at least 2 entries should be present");
    }

    private static Account buildAccount(String assetCode, Account.Purpose purpose, Direction direction) {
        return Account.builder()
                .id(UUID.randomUUID())
                .assetCode(assetCode)
                .purpose(purpose)
                .balance(DEFAULT_BALANCE)
                .normalBalance(direction)
                .build();
    }

    private static Entry buildEntry(Account account, Direction direction, long amount, Entry.Type type) {
        return Entry.builder()
                .account(account)
                .direction(direction)
                .amount(amount)
                .type(type)
                .build();
    }
}

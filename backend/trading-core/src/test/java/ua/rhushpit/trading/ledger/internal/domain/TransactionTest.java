package ua.rhushpit.trading.ledger.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import ua.rhushpit.trading.ledger.exception.AccountMismatchException;
import ua.rhushpit.trading.ledger.exception.InsufficientFundsException;
import ua.rhushpit.trading.ledger.exception.UnbalancedTransactionException;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;

class TransactionTest {

    private static final String AAPL_ASSET_CODE = "AAPL";
    private static final String USD_ASSET_CODE = "USD";
    private static final long DEFAULT_BALANCE = 0L;

    @Test
    void shouldCreateValidTransaction() {
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobAaplHold = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);
        Entry debitAapl = buildEntry(bobAapl, Direction.DEBIT, 100L, EntryType.HOLD);
        Entry creditAaplHold = buildEntry(bobAaplHold, Direction.CREDIT, 100L, EntryType.HOLD);

        Assertions.assertThatNoException()
                .isThrownBy(
                        () -> new Transaction("ref", TransactionType.ORDER_HOLD, List.of(debitAapl, creditAaplHold)));
    }

    @Test
    void shouldBuildTradeTransactionsWithMultipleAccountsAndEntries() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account feesUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.FEES, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, EntryType.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, EntryType.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, EntryType.FEE);
        Entry creditEntryFeesUsd = buildEntry(feesUsd, Direction.CREDIT, 100L, EntryType.FEE);
        Entry debitBobHoldAaplEntry = buildEntry(bobHoldAapl, Direction.DEBIT, 10L, EntryType.SHARES_DELIVERY);
        Entry creditAliceAaplEntry = buildEntry(aliceAapl, Direction.CREDIT, 10L, EntryType.SHARES_DELIVERY);

        Assertions.assertThatNoException()
                .isThrownBy(() -> new Transaction(
                        "ref",
                        TransactionType.TRADE,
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
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account feesUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.FEES, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, EntryType.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, EntryType.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, EntryType.FEE);
        Entry creditEntryFeesUsd = buildEntry(feesUsd, Direction.CREDIT, 100L, EntryType.FEE);
        Entry debitBobHoldAaplEntry = buildEntry(bobHoldAapl, Direction.DEBIT, 10L, EntryType.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        TransactionType.TRADE,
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
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account feesUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.FEES, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, EntryType.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, EntryType.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, EntryType.FEE);
        Entry creditEntryFeesUsd = buildEntry(feesUsd, Direction.CREDIT, 100L, EntryType.FEE);
        Entry debitBobHoldUsd = buildEntry(bobHoldUsd, Direction.DEBIT, 10L, EntryType.SHARES_DELIVERY);
        Entry creditAliceAapl = buildEntry(aliceAapl, Direction.CREDIT, 10L, EntryType.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        TransactionType.TRADE,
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
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);

        Account aliceUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);

        Entry debitBobUsd = buildEntry(bobUsd, Direction.DEBIT, 100L, EntryType.TRADE_PAYMENT);
        Entry creditAliceUsd = buildEntry(aliceUsd, Direction.CREDIT, 50L, EntryType.TRADE_PROCEEDS);

        Entry creditBobAapl = buildEntry(bobAapl, Direction.CREDIT, 100L, EntryType.SHARES_DELIVERY);
        Entry debitAliceAapl = buildEntry(aliceAapl, Direction.DEBIT, 50L, EntryType.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        TransactionType.TRADE,
                        List.of(debitBobUsd, creditAliceUsd, creditBobAapl, debitAliceAapl)))
                .withMessage("Debit and credit must be equal");
    }

    @Test
    void shouldFailTransactionWhenNotBalancedEntries() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);

        Entry tradePaymentDebitAliceHold = buildEntry(aliceHoldUsd, Direction.DEBIT, 148000L, EntryType.TRADE_PAYMENT);
        Entry tradeProceedCreditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 148000L, EntryType.TRADE_PROCEEDS);
        Entry debitAliceHoldUsdFee = buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, EntryType.FEE);
        Entry debitBobHoldAaplEntry = buildEntry(bobHoldAapl, Direction.DEBIT, 10L, EntryType.SHARES_DELIVERY);
        Entry creditAliceAaplEntry = buildEntry(aliceAapl, Direction.CREDIT, 10L, EntryType.SHARES_DELIVERY);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction(
                        "ref",
                        TransactionType.TRADE,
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
        Account bobAaplCreditAccount =
                buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Account bobAaplCreditHoldAccount =
                buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, DEFAULT_BALANCE);
        Entry debitAapl = buildEntry(bobAaplCreditAccount, Direction.DEBIT, 0L, EntryType.HOLD);
        Entry creditAapl = buildEntry(bobAaplCreditHoldAccount, Direction.CREDIT, 100L, EntryType.HOLD);
        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction("ref", TransactionType.ORDER_HOLD, List.of(debitAapl, creditAapl)))
                .withMessage("Amount must be greater than 0");
    }

    @Test
    void shouldFailWhenOnlyOneEntry() {
        Account bobAaplCreditAccount =
                buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, DEFAULT_BALANCE);
        Entry debitAapl = buildEntry(bobAaplCreditAccount, Direction.DEBIT, 100L, EntryType.HOLD);

        Assertions.assertThatExceptionOfType(UnbalancedTransactionException.class)
                .isThrownBy(() -> new Transaction("ref", TransactionType.ORDER_HOLD, List.of(debitAapl)))
                .withMessage("Entries must not be empty and at least 2 entries should be present");
    }

    @Test
    void shouldUpdateAccountBalancesForTransactionAmounts() {
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 100L);
        Account bobAaplHold = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 100L);
        Entry debitAapl = buildEntry(bobAapl, Direction.DEBIT, 100L, EntryType.HOLD);
        Entry creditAaplHold = buildEntry(bobAaplHold, Direction.CREDIT, 100L, EntryType.HOLD);

        Transaction transaction =
                new Transaction("ref", TransactionType.ORDER_HOLD, List.of(debitAapl, creditAaplHold));

        List<Account> updatedAccounts = transaction.postToAccounts();

        assertThat(updatedAccounts).containsExactlyInAnyOrder(withBalance(bobAapl, 0L), withBalance(bobAaplHold, 200L));
    }

    @Test
    void shouldFailBalanceUpdateWhenUserAccountDoesNotHaveSufficientAmount() {
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);
        Account bobAaplHold = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 100L);
        Entry debitAapl = buildEntry(bobAapl, Direction.DEBIT, 100L, EntryType.HOLD);
        Entry creditAaplHold = buildEntry(bobAaplHold, Direction.CREDIT, 100L, EntryType.HOLD);

        Transaction transaction =
                new Transaction("ref", TransactionType.ORDER_HOLD, List.of(debitAapl, creditAaplHold));

        assertThatExceptionOfType(InsufficientFundsException.class)
                .isThrownBy(transaction::postToAccounts)
                .extracting(InsufficientFundsException::getAccountId)
                .isEqualTo(bobAapl.id());
    }

    @Test
    void shouldFailBalanceUpdateWhenHoldAccountDoesNotHaveSufficientAmount() {
        Account bobAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 100L);
        Account bobAaplHold = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 0L);
        Entry creditBobAapl = buildEntry(bobAapl, Direction.CREDIT, 100L, EntryType.HOLD);
        Entry debitBobAaplHold = buildEntry(bobAaplHold, Direction.DEBIT, 100L, EntryType.HOLD);

        Transaction transaction =
                new Transaction("ref", TransactionType.ORDER_HOLD, List.of(creditBobAapl, debitBobAaplHold));

        assertThatExceptionOfType(InsufficientFundsException.class)
                .isThrownBy(transaction::postToAccounts)
                .extracting(InsufficientFundsException::getAccountId)
                .isEqualTo(bobAaplHold.id());
    }

    @Test
    void shouldIncreaseBalancesOnDeposit() {
        Account treasuryUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.TREASURY, Direction.DEBIT, 0L);
        Account aliceUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);
        Entry debitTreasury = buildEntry(treasuryUsd, Direction.DEBIT, 100L, EntryType.DEPOSIT);
        Entry creditAliceUsd = buildEntry(aliceUsd, Direction.CREDIT, 100L, EntryType.DEPOSIT);

        Transaction transaction =
                new Transaction("deposit:1", TransactionType.DEPOSIT, List.of(debitTreasury, creditAliceUsd));

        List<Account> updatedAccounts = transaction.postToAccounts();

        assertThat(updatedAccounts)
                .containsExactlyInAnyOrder(withBalance(treasuryUsd, 100L), withBalance(aliceUsd, 100L));
    }

    @Test
    void shouldAllowNegativeBalanceForFeesAccount() {
        // TRADE type is used because a dedicated refund transaction type does not exist in Stage 1.
        Account feesUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.FEES, Direction.CREDIT, 0L);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);
        Entry debitFees = buildEntry(feesUsd, Direction.DEBIT, 100L, EntryType.FEE);
        Entry creditBobUsd = buildEntry(bobUsd, Direction.CREDIT, 100L, EntryType.FEE);

        Transaction transaction =
                new Transaction("fee-refund:1", TransactionType.TRADE, List.of(debitFees, creditBobUsd));

        List<Account> updatedAccounts = transaction.postToAccounts();

        assertThat(updatedAccounts).containsExactlyInAnyOrder(withBalance(feesUsd, -100L), withBalance(bobUsd, 100L));
    }

    @Test
    void shouldPostTradeWithTwoEntriesOnTheSameAccount() {
        // Стан після кроків hold: у Alice на HOLD USD $1 501, у Bob на HOLD 10 AAPL
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 150_100L);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);
        Account feesUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.FEES, Direction.CREDIT, 0L);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 10L);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);

        Transaction trade = new Transaction(
                "trade:T1",
                TransactionType.TRADE,
                List.of(
                        // два entries на ОДИН акаунт: оплата + комісія
                        buildEntry(aliceHoldUsd, Direction.DEBIT, 148_000L, EntryType.TRADE_PAYMENT),
                        buildEntry(aliceHoldUsd, Direction.DEBIT, 100L, EntryType.FEE),
                        buildEntry(bobUsd, Direction.CREDIT, 148_000L, EntryType.TRADE_PROCEEDS),
                        buildEntry(feesUsd, Direction.CREDIT, 100L, EntryType.FEE),
                        buildEntry(bobHoldAapl, Direction.DEBIT, 10L, EntryType.SHARES_DELIVERY),
                        buildEntry(aliceAapl, Direction.CREDIT, 10L, EntryType.SHARES_DELIVERY)));

        List<Account> updated = trade.postToAccounts();

        // один результат на акаунт, не на entry
        assertThat(updated)
                .containsExactlyInAnyOrder(
                        withBalance(aliceHoldUsd, 2_000L), // 150 100 − 148 000 − 100: залишок $20 чекає на release
                        withBalance(bobUsd, 148_000L), // Bob отримав $1 480
                        withBalance(feesUsd, 100L), // платформа заробила $1
                        withBalance(bobHoldAapl, 0L), // акції Bob пішли з hold
                        withBalance(aliceAapl, 10L)); // Alice отримала 10 AAPL
    }

    @Test
    void shouldDeclineTradeWithTwoEntriesOnTheSameAccountWhenAccountsDoesNotMatch() {
        Account aliceHoldUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 150_100L);
        Account bobUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);
        Account feesUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.FEES, Direction.CREDIT, 0L);
        Account bobHoldAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.HOLD, Direction.CREDIT, 10L);
        Account aliceAapl = buildAccount(AAPL_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 0L);

        Transaction trade = new Transaction(
                "trade:T1",
                TransactionType.TRADE,
                List.of(
                        buildEntry(aliceHoldUsd, Direction.DEBIT, 148_000L, EntryType.TRADE_PAYMENT),
                        // same Alice account with different balance
                        buildEntry(
                                aliceHoldUsd.toBuilder().balance(100_000L).build(),
                                Direction.DEBIT,
                                100L,
                                EntryType.FEE),
                        buildEntry(bobUsd, Direction.CREDIT, 148_000L, EntryType.TRADE_PROCEEDS),
                        buildEntry(feesUsd, Direction.CREDIT, 100L, EntryType.FEE),
                        buildEntry(bobHoldAapl, Direction.DEBIT, 10L, EntryType.SHARES_DELIVERY),
                        buildEntry(aliceAapl, Direction.CREDIT, 10L, EntryType.SHARES_DELIVERY)));

        assertThatExceptionOfType(AccountMismatchException.class).isThrownBy(trade::postToAccounts);
    }

    @Test
    void shouldAllowNegativeBalanceForTreasuryOnWithdrawal() {
        // Simulates a withdrawal: TREASURY (debit-normal) decreases on CREDIT,
        // Alice USD (credit-normal) decreases on DEBIT.
        // DEPOSIT type is reused as WITHDRAWAL is not yet introduced in Stage 1.
        Account treasuryUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.TREASURY, Direction.DEBIT, 0L);
        Account aliceUsd = buildAccount(USD_ASSET_CODE, AccountPurpose.USER, Direction.CREDIT, 100L);
        Entry creditTreasury = buildEntry(treasuryUsd, Direction.CREDIT, 100L, EntryType.DEPOSIT);
        Entry debitAliceUsd = buildEntry(aliceUsd, Direction.DEBIT, 100L, EntryType.DEPOSIT);

        Transaction transaction =
                new Transaction("withdrawal:1", TransactionType.DEPOSIT, List.of(creditTreasury, debitAliceUsd));

        List<Account> updatedAccounts = transaction.postToAccounts();

        assertThat(updatedAccounts)
                .containsExactlyInAnyOrder(withBalance(treasuryUsd, -100L), withBalance(aliceUsd, 0L));
    }

    private static Account withBalance(Account account, long balance) {
        return account.toBuilder().balance(balance).build();
    }

    private static Account buildAccount(String assetCode, AccountPurpose purpose, Direction direction, long balance) {
        return Account.builder()
                .id(UUID.randomUUID())
                .assetCode(assetCode)
                .purpose(purpose)
                .balance(balance)
                .normalBalance(direction)
                .build();
    }

    private static Entry buildEntry(Account account, Direction direction, long amount, EntryType type) {
        return Entry.builder()
                .account(account)
                .direction(direction)
                .amount(amount)
                .type(type)
                .build();
    }
}

package ua.rhushpit.trading.ledger.internal.data.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.TransactionEntity;
import ua.rhushpit.trading.ledger.internal.domain.Account;
import ua.rhushpit.trading.ledger.internal.domain.Entry;
import ua.rhushpit.trading.ledger.internal.domain.Transaction;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;

class TransactionMapperTest {
    private final TransactionMapper mapper = new TransactionMapper();

    @Test
    void shouldMapTransactionAndEntriesWithBidirectionalLink() {
        Account treasuryUsd = Account.builder()
                .id(UUID.randomUUID())
                .purpose(AccountPurpose.TREASURY)
                .assetCode("USD")
                .balance(0L)
                .normalBalance(Direction.DEBIT)
                .build();

        Account userUsd = Account.builder()
                .id(UUID.randomUUID())
                .purpose(AccountPurpose.USER)
                .assetCode("USD")
                .balance(0L)
                .normalBalance(Direction.CREDIT)
                .build();

        Entry debitEntry = Entry.builder()
                .account(treasuryUsd)
                .type(EntryType.DEPOSIT)
                .direction(Direction.DEBIT)
                .amount(150_000L)
                .build();

        Entry creditEntry = Entry.builder()
                .account(userUsd)
                .type(EntryType.DEPOSIT)
                .direction(Direction.CREDIT)
                .amount(150_000L)
                .build();

        Transaction transaction =
                new Transaction("deposit:req-1", TransactionType.DEPOSIT, List.of(debitEntry, creditEntry));

        TransactionEntity entity = mapper.toEntity(transaction);

        assertThat(entity.getReference()).isEqualTo("deposit:req-1");
        assertThat(entity.getType()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(entity.getEntries()).hasSize(2);

        EntryEntity mappedDebit = entity.getEntries().getFirst();
        assertThat(mappedDebit.getAccountId()).isEqualTo(treasuryUsd.id());
        assertThat(mappedDebit.getType()).isEqualTo(EntryType.DEPOSIT);
        assertThat(mappedDebit.getDirection()).isEqualTo(Direction.DEBIT);
        assertThat(mappedDebit.getAmount()).isEqualTo(150_000L);
        assertThat(mappedDebit.getTransaction()).isSameAs(entity);

        EntryEntity mappedCredit = entity.getEntries().get(1);
        assertThat(mappedCredit.getAccountId()).isEqualTo(userUsd.id());
        assertThat(mappedCredit.getType()).isEqualTo(EntryType.DEPOSIT);
        assertThat(mappedCredit.getDirection()).isEqualTo(Direction.CREDIT);
        assertThat(mappedCredit.getAmount()).isEqualTo(150_000L);
        assertThat(mappedCredit.getTransaction()).isSameAs(entity);
    }

    @Test
    void shouldMapMultiAssetTradeEntriesInOrder() {
        Account aliceHoldUsd = account("USD", AccountPurpose.HOLD, Direction.CREDIT);
        Account bobUserUsd = account("USD", AccountPurpose.USER, Direction.CREDIT);
        Account feesUsd = account("USD", AccountPurpose.FEES, Direction.CREDIT);
        Account bobHoldAapl = account("AAPL", AccountPurpose.HOLD, Direction.CREDIT);
        Account aliceUserAapl = account("AAPL", AccountPurpose.USER, Direction.CREDIT);

        List<Entry> entries = List.of(
                Entry.builder()
                        .account(aliceHoldUsd)
                        .type(EntryType.TRADE_PAYMENT)
                        .direction(Direction.DEBIT)
                        .amount(148_000L)
                        .build(),
                Entry.builder()
                        .account(aliceHoldUsd)
                        .type(EntryType.FEE)
                        .direction(Direction.DEBIT)
                        .amount(100L)
                        .build(),
                Entry.builder()
                        .account(bobUserUsd)
                        .type(EntryType.TRADE_PROCEEDS)
                        .direction(Direction.CREDIT)
                        .amount(148_000L)
                        .build(),
                Entry.builder()
                        .account(feesUsd)
                        .type(EntryType.FEE)
                        .direction(Direction.CREDIT)
                        .amount(100L)
                        .build(),
                Entry.builder()
                        .account(bobHoldAapl)
                        .type(EntryType.SHARES_DELIVERY)
                        .direction(Direction.DEBIT)
                        .amount(10L)
                        .build(),
                Entry.builder()
                        .account(aliceUserAapl)
                        .type(EntryType.SHARES_DELIVERY)
                        .direction(Direction.CREDIT)
                        .amount(10L)
                        .build());

        Transaction trade = new Transaction("trade:T1", TransactionType.TRADE, entries);

        TransactionEntity entity = mapper.toEntity(trade);

        assertThat(entity.getReference()).isEqualTo("trade:T1");
        assertThat(entity.getType()).isEqualTo(TransactionType.TRADE);
        assertThat(entity.getEntries())
                .hasSize(6)
                .allSatisfy(e -> assertThat(e.getTransaction()).isSameAs(entity));
        assertThat(entity.getEntries())
                .extracting(
                        EntryEntity::getAccountId,
                        EntryEntity::getType,
                        EntryEntity::getDirection,
                        EntryEntity::getAmount)
                .containsExactly(
                        tuple(aliceHoldUsd.id(), EntryType.TRADE_PAYMENT, Direction.DEBIT, 148_000L),
                        tuple(aliceHoldUsd.id(), EntryType.FEE, Direction.DEBIT, 100L),
                        tuple(bobUserUsd.id(), EntryType.TRADE_PROCEEDS, Direction.CREDIT, 148_000L),
                        tuple(feesUsd.id(), EntryType.FEE, Direction.CREDIT, 100L),
                        tuple(bobHoldAapl.id(), EntryType.SHARES_DELIVERY, Direction.DEBIT, 10L),
                        tuple(aliceUserAapl.id(), EntryType.SHARES_DELIVERY, Direction.CREDIT, 10L));
    }

    private static Account account(String assetCode, AccountPurpose purpose, Direction normalBalance) {
        return Account.builder()
                .id(UUID.randomUUID())
                .purpose(purpose)
                .assetCode(assetCode)
                .balance(0L)
                .normalBalance(normalBalance)
                .build();
    }
}

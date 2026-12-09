package ua.rhushpit.trading.ledger.internal.data.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.TransactionEntity;
import ua.rhushpit.trading.ledger.internal.domain.Account;
import ua.rhushpit.trading.ledger.internal.domain.Direction;
import ua.rhushpit.trading.ledger.internal.domain.Entry;
import ua.rhushpit.trading.ledger.internal.domain.Transaction;

class TransactionMapperTest {
    private final TransactionMapper mapper = new TransactionMapper();

    @Test
    void shouldMapTransactionAndEntriesWithBidirectionalLink() {
        Account treasuryUsd = Account.builder()
                .id(UUID.randomUUID())
                .purpose(Account.Purpose.TREASURY)
                .assetCode("USD")
                .balance(0L)
                .normalBalance(Direction.DEBIT)
                .build();

        Account userUsd = Account.builder()
                .id(UUID.randomUUID())
                .purpose(Account.Purpose.USER)
                .assetCode("USD")
                .balance(0L)
                .normalBalance(Direction.CREDIT)
                .build();

        Entry debitEntry = Entry.builder()
                .account(treasuryUsd)
                .type(Entry.Type.DEPOSIT)
                .direction(Direction.DEBIT)
                .amount(150_000L)
                .build();

        Entry creditEntry = Entry.builder()
                .account(userUsd)
                .type(Entry.Type.DEPOSIT)
                .direction(Direction.CREDIT)
                .amount(150_000L)
                .build();

        Transaction transaction =
                new Transaction("deposit:req-1", Transaction.TransactionType.DEPOSIT, List.of(debitEntry, creditEntry));

        TransactionEntity entity = mapper.toEntity(transaction);

        assertThat(entity.getReference()).isEqualTo("deposit:req-1");
        assertThat(entity.getType()).isEqualTo(Transaction.TransactionType.DEPOSIT);
        assertThat(entity.getEntries()).hasSize(2);

        EntryEntity mappedDebit = entity.getEntries().get(0);
        assertThat(mappedDebit.getAccountId()).isEqualTo(treasuryUsd.id());
        assertThat(mappedDebit.getType()).isEqualTo(Entry.Type.DEPOSIT);
        assertThat(mappedDebit.getDirection()).isEqualTo(Direction.DEBIT);
        assertThat(mappedDebit.getAmount()).isEqualTo(150_000L);
        assertThat(mappedDebit.getTransaction()).isSameAs(entity);

        EntryEntity mappedCredit = entity.getEntries().get(1);
        assertThat(mappedCredit.getAccountId()).isEqualTo(userUsd.id());
        assertThat(mappedCredit.getType()).isEqualTo(Entry.Type.DEPOSIT);
        assertThat(mappedCredit.getDirection()).isEqualTo(Direction.CREDIT);
        assertThat(mappedCredit.getAmount()).isEqualTo(150_000L);
        assertThat(mappedCredit.getTransaction()).isSameAs(entity);
    }

    @Test
    void shouldMapMultiAssetTradeEntriesInOrder() {
        Account aliceHoldUsd = account("USD", Account.Purpose.HOLD, Direction.CREDIT);
        Account bobUserUsd = account("USD", Account.Purpose.USER, Direction.CREDIT);
        Account feesUsd = account("USD", Account.Purpose.FEES, Direction.CREDIT);
        Account bobHoldAapl = account("AAPL", Account.Purpose.HOLD, Direction.CREDIT);
        Account aliceUserAapl = account("AAPL", Account.Purpose.USER, Direction.CREDIT);

        List<Entry> entries = List.of(
                Entry.builder()
                        .account(aliceHoldUsd)
                        .type(Entry.Type.TRADE_PAYMENT)
                        .direction(Direction.DEBIT)
                        .amount(148_000L)
                        .build(),
                Entry.builder()
                        .account(aliceHoldUsd)
                        .type(Entry.Type.FEE)
                        .direction(Direction.DEBIT)
                        .amount(100L)
                        .build(),
                Entry.builder()
                        .account(bobUserUsd)
                        .type(Entry.Type.TRADE_PROCEEDS)
                        .direction(Direction.CREDIT)
                        .amount(148_000L)
                        .build(),
                Entry.builder()
                        .account(feesUsd)
                        .type(Entry.Type.FEE)
                        .direction(Direction.CREDIT)
                        .amount(100L)
                        .build(),
                Entry.builder()
                        .account(bobHoldAapl)
                        .type(Entry.Type.SHARES_DELIVERY)
                        .direction(Direction.DEBIT)
                        .amount(10L)
                        .build(),
                Entry.builder()
                        .account(aliceUserAapl)
                        .type(Entry.Type.SHARES_DELIVERY)
                        .direction(Direction.CREDIT)
                        .amount(10L)
                        .build());

        Transaction trade = new Transaction("trade:T1", Transaction.TransactionType.TRADE, entries);

        TransactionEntity entity = mapper.toEntity(trade);

        assertThat(entity.getReference()).isEqualTo("trade:T1");
        assertThat(entity.getType()).isEqualTo(Transaction.TransactionType.TRADE);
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
                        tuple(aliceHoldUsd.id(), Entry.Type.TRADE_PAYMENT, Direction.DEBIT, 148_000L),
                        tuple(aliceHoldUsd.id(), Entry.Type.FEE, Direction.DEBIT, 100L),
                        tuple(bobUserUsd.id(), Entry.Type.TRADE_PROCEEDS, Direction.CREDIT, 148_000L),
                        tuple(feesUsd.id(), Entry.Type.FEE, Direction.CREDIT, 100L),
                        tuple(bobHoldAapl.id(), Entry.Type.SHARES_DELIVERY, Direction.DEBIT, 10L),
                        tuple(aliceUserAapl.id(), Entry.Type.SHARES_DELIVERY, Direction.CREDIT, 10L));
    }

    private static Account account(String assetCode, Account.Purpose purpose, Direction normalBalance) {
        return Account.builder()
                .id(UUID.randomUUID())
                .purpose(purpose)
                .assetCode(assetCode)
                .balance(0L)
                .normalBalance(normalBalance)
                .build();
    }
}

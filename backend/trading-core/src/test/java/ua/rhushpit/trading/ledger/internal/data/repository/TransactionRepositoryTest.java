package ua.rhushpit.trading.ledger.internal.data.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import ua.rhushpit.trading.TestcontainersConfiguration;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.TransactionEntity;
import ua.rhushpit.trading.ledger.internal.domain.Account;
import ua.rhushpit.trading.ledger.internal.domain.Direction;
import ua.rhushpit.trading.ledger.internal.domain.Entry;
import ua.rhushpit.trading.ledger.internal.domain.Transaction;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class TransactionRepositoryTest {
    private static final UUID USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    private AccountEntity userUsdAccount;
    private AccountEntity holdUsdAccount;

    @BeforeEach
    void setUp() {
        userUsdAccount =
                accountRepository.save(createAccount(USER_ID, Account.Purpose.USER, "USD", Direction.CREDIT, 10_000L));
        holdUsdAccount =
                accountRepository.save(createAccount(USER_ID, Account.Purpose.HOLD, "USD", Direction.CREDIT, 0L));
    }

    @Test
    void shouldSaveTransactionWithTwoEntries() {
        EntryEntity debitEntry = new EntryEntity();
        debitEntry.setAccountId(userUsdAccount.getId());
        debitEntry.setDirection(Direction.DEBIT);
        debitEntry.setAmount(1_000L);
        debitEntry.setType(Entry.Type.HOLD);

        EntryEntity creditEntry = new EntryEntity();
        creditEntry.setAccountId(holdUsdAccount.getId());
        creditEntry.setDirection(Direction.CREDIT);
        creditEntry.setAmount(1_000L);
        creditEntry.setType(Entry.Type.HOLD);

        TransactionEntity transaction = new TransactionEntity();
        transaction.setReference("order:1:hold");
        transaction.setType(Transaction.TransactionType.ORDER_HOLD);
        transaction.addEntries(List.of(debitEntry, creditEntry));

        TransactionEntity saved = transactionRepository.saveAndFlush(transaction);

        entityManager.clear();

        saved = transactionRepository.findById(saved.getId()).orElseThrow();

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getEntries()).hasSize(2);
        assertThat(saved.getEntries()).allSatisfy(entry -> {
            assertThat(entry.getId()).isNotNull();
            assertThat(entry.getCreatedAt()).isNotNull();
        });
    }

    private static AccountEntity createAccount(
            UUID ownerId, Account.Purpose purpose, String assetCode, Direction normalBalance, long initialBalance) {
        AccountEntity account = new AccountEntity();
        account.setOwnerId(ownerId);
        account.setPurpose(purpose);
        account.setAssetCode(assetCode);
        account.setNormalBalance(normalBalance);
        account.setBalance(initialBalance);
        return account;
    }
}

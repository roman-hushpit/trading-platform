package ua.rhushpit.trading.ledger.internal.impl;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.PostingResult;
import ua.rhushpit.trading.ledger.Rejected;
import ua.rhushpit.trading.ledger.exception.AccountNotFoundException;
import ua.rhushpit.trading.ledger.exception.ConcurrencyRetryExhaustedException;
import ua.rhushpit.trading.ledger.exception.IdempotencyConflictException;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.TransactionEntity;
import ua.rhushpit.trading.ledger.internal.data.mapper.AccountMapper;
import ua.rhushpit.trading.ledger.internal.data.mapper.TransactionMapper;
import ua.rhushpit.trading.ledger.internal.data.repository.AccountRepository;
import ua.rhushpit.trading.ledger.internal.data.repository.TransactionRepository;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.RejectionReason;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.shared.data.AdvisoryLockManager;
import ua.rhushpit.trading.shared.data.LockNamespace;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;
import ua.rhushpit.trading.shared.retry.RetryProperties;
import ua.rhushpit.trading.shared.retry.impl.SpringRetryExecutor;

@ExtendWith(MockitoExtension.class)
class PostTransactionServiceImplTest {
    private static final UUID TREASURY_USD_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID ALICE_USD_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AdvisoryLockManager advisoryLockManager;

    private RetryExecutor retryExecutor;

    @Mock
    private TransactionRepository transactionRepository;

    private PostTransactionServiceImpl service;

    @BeforeEach
    void setUp() {
        retryExecutor = new SpringRetryExecutor(new RetryProperties(Map.of(
                RetryProfile.CONCURRENCY_CONFLICT, new RetryProperties.ProfileConfig(2, Duration.ZERO, 1.0),
                RetryProfile.MATCHING_WORKER, new RetryProperties.ProfileConfig(2, Duration.ZERO, 1.0))));

        service = new PostTransactionServiceImpl(
                retryExecutor,
                transactionManager,
                accountRepository,
                transactionRepository,
                new TransactionMapper(),
                new AccountMapper(),
                advisoryLockManager);
    }

    @Test
    void shouldAcquireReferenceLockBeforeCheckingIdempotency() {
        PostTransactionCommand command = depositCommand("deposit:1", 10_000L);
        TransactionEntity existing = existingDepositEntity(UUID.randomUUID(), "deposit:1", 10_000L);
        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.of(existing));

        service.post(command);

        // The lock must come first: checking the reference without it lets a concurrent
        // transaction with the same reference return a false Rejected (see the comment in the service).
        InOrder inOrder = inOrder(advisoryLockManager, transactionRepository);
        inOrder.verify(advisoryLockManager)
                .acquireTransactionLock(LockNamespace.TRANSACTION_POSTING, "deposit:1".hashCode());
        inOrder.verify(transactionRepository).findByReference("deposit:1");
    }

    @Test
    void shouldPostDepositTransactionAndUpdateBalances() {
        PostTransactionCommand command = depositCommand("deposit:1", 10_000L);
        AccountEntity treasury = accountEntity(TREASURY_USD_ID, AccountPurpose.TREASURY, "USD", Direction.DEBIT, 0L);
        AccountEntity alice = accountEntity(ALICE_USD_ID, AccountPurpose.USER, "USD", Direction.CREDIT, 5_000L);

        UUID savedTxId = UUID.randomUUID();
        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdAsc(Set.of(TREASURY_USD_ID, ALICE_USD_ID)))
                .thenReturn(List.of(treasury, alice));
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(invocation -> {
            TransactionEntity entity = invocation.getArgument(0);
            ReflectionTestUtils.setField(entity, "id", savedTxId);
            return entity;
        });

        PostingResult result = service.post(command);

        assertThat(result).isEqualTo(new Posted(savedTxId, false));
        assertThat(treasury.getBalance()).isEqualTo(10_000L);
        assertThat(alice.getBalance()).isEqualTo(15_000L);
        verify(accountRepository).saveAllAndFlush(anyIterable());
        verify(transactionRepository).save(any(TransactionEntity.class));
    }

    @Test
    void shouldReturnExistingTransactionOnIdempotentReplay() {
        PostTransactionCommand command = depositCommand("deposit:1", 10_000L);
        UUID existingTxId = UUID.randomUUID();
        TransactionEntity existing = existingDepositEntity(existingTxId, "deposit:1", 10_000L);

        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.of(existing));

        PostingResult result = service.post(command);

        assertThat(result).isEqualTo(new Posted(existingTxId, true));
        verify(accountRepository, never()).findAllByIdInOrderByIdAsc(any());
        verify(accountRepository, never()).saveAll(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void shouldThrowIdempotencyConflictWhenSameReferenceHasDifferentAmount() {
        PostTransactionCommand command = depositCommand("deposit:1", 20_000L);
        TransactionEntity existing = existingDepositEntity(UUID.randomUUID(), "deposit:1", 10_000L);

        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.post(command)).isInstanceOf(IdempotencyConflictException.class);

        verify(accountRepository, never()).saveAll(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void shouldThrowAccountNotFoundWhenAccountDoesNotExist() {
        PostTransactionCommand command = depositCommand("deposit:1", 10_000L);
        AccountEntity treasury = accountEntity(TREASURY_USD_ID, AccountPurpose.TREASURY, "USD", Direction.DEBIT, 0L);

        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdAsc(Set.of(TREASURY_USD_ID, ALICE_USD_ID)))
                .thenReturn(List.of(treasury)); // Alice's account missing

        assertThatThrownBy(() -> service.post(command)).isInstanceOf(AccountNotFoundException.class);

        verify(transactionRepository, never()).save(any());
    }

    @Test
    void shouldReturnRejectedWhenUserHasInsufficientFundsForHold() {
        UUID aliceHoldId = UUID.randomUUID();
        PostTransactionCommand holdCommand = new PostTransactionCommand(
                "order:1:hold",
                TransactionType.ORDER_HOLD,
                List.of(
                        new PostTransactionCommand.EntryLine(ALICE_USD_ID, Direction.DEBIT, 10_000L, EntryType.HOLD),
                        new PostTransactionCommand.EntryLine(aliceHoldId, Direction.CREDIT, 10_000L, EntryType.HOLD)));

        AccountEntity aliceUser = accountEntity(ALICE_USD_ID, AccountPurpose.USER, "USD", Direction.CREDIT, 2_000L);
        AccountEntity aliceHold = accountEntity(aliceHoldId, AccountPurpose.HOLD, "USD", Direction.CREDIT, 0L);

        when(transactionRepository.findByReference("order:1:hold")).thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdAsc(Set.of(ALICE_USD_ID, aliceHoldId)))
                .thenReturn(List.of(aliceUser, aliceHold));

        PostingResult result = service.post(holdCommand);

        assertThat(result).isEqualTo(new Rejected(RejectionReason.INSUFFICIENT_FUNDS, ALICE_USD_ID));
        verify(accountRepository, never()).saveAll(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void shouldRetryAndSucceedOnOptimisticLockException() {
        PostTransactionCommand command = depositCommand("deposit:1", 10_000L);
        AccountEntity treasury = accountEntity(TREASURY_USD_ID, AccountPurpose.TREASURY, "USD", Direction.DEBIT, 0L);
        AccountEntity alice = accountEntity(ALICE_USD_ID, AccountPurpose.USER, "USD", Direction.CREDIT, 0L);
        UUID savedTxId = UUID.randomUUID();

        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdAsc(Set.of(TREASURY_USD_ID, ALICE_USD_ID)))
                .thenReturn(List.of(treasury, alice));
        when(accountRepository.saveAllAndFlush(anyIterable()))
                .thenThrow(new ObjectOptimisticLockingFailureException(AccountEntity.class, ALICE_USD_ID))
                .thenAnswer(invocation -> new ArrayList<>(invocation.getArgument(0)));
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(invocation -> {
            TransactionEntity entity = invocation.getArgument(0);
            ReflectionTestUtils.setField(entity, "id", savedTxId);
            return entity;
        });

        PostingResult result = service.post(command);

        assertThat(result).isEqualTo(new Posted(savedTxId, false));
        verify(accountRepository, times(2)).saveAllAndFlush(anyIterable());
        verify(transactionRepository, times(1)).save(any(TransactionEntity.class));
    }

    @Test
    void shouldThrowConcurrencyRetryExhaustedWhenOptimisticLockPersists() {
        PostTransactionCommand command = depositCommand("deposit:1", 10_000L);
        AccountEntity treasury = accountEntity(TREASURY_USD_ID, AccountPurpose.TREASURY, "USD", Direction.DEBIT, 0L);
        AccountEntity alice = accountEntity(ALICE_USD_ID, AccountPurpose.USER, "USD", Direction.CREDIT, 0L);

        when(transactionRepository.findByReference("deposit:1")).thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdAsc(Set.of(TREASURY_USD_ID, ALICE_USD_ID)))
                .thenReturn(List.of(treasury, alice));
        when(accountRepository.saveAllAndFlush(anyIterable()))
                .thenThrow(new ObjectOptimisticLockingFailureException(AccountEntity.class, ALICE_USD_ID));
        assertThatThrownBy(() -> service.post(command)).isInstanceOf(ConcurrencyRetryExhaustedException.class);
        // Initial attempt + 2 retries = 3 total attempts
        verify(accountRepository, times(3)).saveAllAndFlush(anyIterable());
        verify(transactionRepository, never()).save(any());
    }

    private static PostTransactionCommand depositCommand(String reference, long amount) {
        return new PostTransactionCommand(
                reference,
                TransactionType.DEPOSIT,
                List.of(
                        new PostTransactionCommand.EntryLine(
                                TREASURY_USD_ID, Direction.DEBIT, amount, EntryType.DEPOSIT),
                        new PostTransactionCommand.EntryLine(
                                ALICE_USD_ID, Direction.CREDIT, amount, EntryType.DEPOSIT)));
    }

    private static AccountEntity accountEntity(
            UUID id, AccountPurpose purpose, String assetCode, Direction normalBalance, long balance) {
        AccountEntity entity = new AccountEntity();
        ReflectionTestUtils.setField(entity, "id", id);
        entity.setPurpose(purpose);
        entity.setAssetCode(assetCode);
        entity.setNormalBalance(normalBalance);
        entity.setBalance(balance);
        return entity;
    }

    private static TransactionEntity existingDepositEntity(UUID txId, String reference, long amount) {
        EntryEntity debit = new EntryEntity();
        debit.setAccountId(TREASURY_USD_ID);
        debit.setDirection(Direction.DEBIT);
        debit.setAmount(amount);
        debit.setType(EntryType.DEPOSIT);
        EntryEntity credit = new EntryEntity();
        credit.setAccountId(ALICE_USD_ID);
        credit.setDirection(Direction.CREDIT);
        credit.setAmount(amount);
        credit.setType(EntryType.DEPOSIT);
        TransactionEntity entity = new TransactionEntity();
        ReflectionTestUtils.setField(entity, "id", txId);
        entity.setReference(reference);
        entity.setType(TransactionType.DEPOSIT);
        entity.addEntries(List.of(debit, credit));
        return entity;
    }
}

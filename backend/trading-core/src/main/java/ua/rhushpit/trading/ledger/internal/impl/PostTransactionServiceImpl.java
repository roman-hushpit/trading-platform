package ua.rhushpit.trading.ledger.internal.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.Posted;
import ua.rhushpit.trading.ledger.PostingResult;
import ua.rhushpit.trading.ledger.Rejected;
import ua.rhushpit.trading.ledger.exception.AccountNotFoundException;
import ua.rhushpit.trading.ledger.exception.ConcurrencyRetryExhaustedException;
import ua.rhushpit.trading.ledger.exception.IdempotencyConflictException;
import ua.rhushpit.trading.ledger.exception.InsufficientFundsException;
import ua.rhushpit.trading.ledger.exception.LedgerException;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.TransactionEntity;
import ua.rhushpit.trading.ledger.internal.data.mapper.AccountMapper;
import ua.rhushpit.trading.ledger.internal.data.mapper.TransactionMapper;
import ua.rhushpit.trading.ledger.internal.data.repository.AccountRepository;
import ua.rhushpit.trading.ledger.internal.data.repository.TransactionRepository;
import ua.rhushpit.trading.ledger.internal.domain.Account;
import ua.rhushpit.trading.ledger.internal.domain.Entry;
import ua.rhushpit.trading.ledger.internal.domain.Transaction;
import ua.rhushpit.trading.ledger.model.RejectionReason;
import ua.rhushpit.trading.shared.data.AdvisoryLockManager;
import ua.rhushpit.trading.shared.data.LockNamespace;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;

@Service
public class PostTransactionServiceImpl implements PostTransactionService {

    private final RetryExecutor retryExecutor;
    private final TransactionTemplate transactionTemplate;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionMapper transactionMapper;
    private final AccountMapper accountMapper;
    private final AdvisoryLockManager advisoryLockManager;

    public PostTransactionServiceImpl(
            RetryExecutor retryExecutor,
            PlatformTransactionManager transactionManager,
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            TransactionMapper transactionMapper,
            AccountMapper accountMapper,
            AdvisoryLockManager advisoryLockManager) {
        this.retryExecutor = retryExecutor;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.transactionMapper = transactionMapper;
        this.accountMapper = accountMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.advisoryLockManager = advisoryLockManager;
    }

    @Override
    public PostingResult post(PostTransactionCommand command) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "post() must not be called inside an existing transaction; use postInCurrentTransaction()");
        }
        try {
            return retryExecutor.execute(
                    RetryProfile.CONCURRENCY_CONFLICT,
                    () -> transactionTemplate.execute(_ -> postTransactionally(command)));
        } catch (ObjectOptimisticLockingFailureException ex) {
            throw new ConcurrencyRetryExhaustedException("Failed after retries", ex);
        } catch (DataIntegrityViolationException ex) {
            throw new LedgerException("Can't post transaction", ex);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public PostingResult postInCurrentTransaction(PostTransactionCommand command) {
        return postTransactionally(command);
    }

    private PostingResult postTransactionally(PostTransactionCommand command) throws LedgerException {
        // Under READ COMMITTED isolation, a concurrent transaction with the same reference can pass its reference check
        // before the first one commits, then read the balances that commit produced, and return a false Rejected.
        advisoryLockManager.acquireTransactionLock(
                LockNamespace.TRANSACTION_POSTING, command.reference().hashCode());
        var result = checkExistingTransactionReference(command);
        if (result.isPresent()) {
            return result.get();
        }
        Map<UUID, AccountEntity> accounts = loadAccounts(command);
        List<PostTransactionCommand.EntryLine> entries = command.entries();
        List<Entry> postedEntries = buildEntries(entries, accounts);
        Transaction transaction = new Transaction(command.reference(), command.type(), postedEntries);

        try {
            List<Account> updatedAccounts = transaction.postToAccounts();
            updateAccountBalances(updatedAccounts, accounts);
            TransactionEntity newTransaction = transactionMapper.toEntity(transaction);
            newTransaction = transactionRepository.save(newTransaction);
            return new Posted(newTransaction.getId(), false);
        } catch (InsufficientFundsException e) {
            return new Rejected(RejectionReason.INSUFFICIENT_FUNDS, e.getAccountId());
        }
    }

    private Optional<Posted> checkExistingTransactionReference(PostTransactionCommand command) {
        var existingTransaction = transactionRepository.findByReference(command.reference());
        if (existingTransaction.isPresent()) {
            TransactionEntity transaction = existingTransaction.get();
            if (isSameTransaction(command, transaction)) {
                return Optional.of(new Posted(transaction.getId(), true));
            }
            throw new IdempotencyConflictException(
                    "Transaction with same reference already exists: " + transaction.getId());
        }
        return Optional.empty();
    }

    private boolean isSameTransaction(PostTransactionCommand command, TransactionEntity transaction) {
        if (!command.type().equals(transaction.getType())) {
            return false;
        }
        List<EntryEntity> transactionEntries = transaction.getEntries();
        List<PostTransactionCommand.EntryLine> commandEntries = command.entries();
        if (transactionEntries.size() != commandEntries.size()) {
            return false;
        }

        return transactionEntries.stream()
                .allMatch(entryEntity -> commandEntries.stream()
                        .anyMatch(commandEntry -> entryEntity.getAccountId().equals(commandEntry.accountId())
                                && entryEntity.getAmount() == commandEntry.amount()
                                && entryEntity.getDirection().equals(commandEntry.direction())
                                && entryEntity.getType().equals(commandEntry.type())));
    }

    private void updateAccountBalances(List<Account> updatedAccounts, Map<UUID, AccountEntity> accounts) {
        updatedAccounts.forEach(account -> {
            AccountEntity accountEntity = accounts.get(account.id());
            accountEntity.setBalance(account.balance());
        });

        // Accounts will be saved in order of their ids, because they are fetched in order of their ids
        // and put into persistence context, blocking order guarantee by hibernate.order_updates
        accountRepository.saveAllAndFlush(accounts.values());
    }

    private List<Entry> buildEntries(
            List<PostTransactionCommand.EntryLine> entryLines, Map<UUID, AccountEntity> accounts) {
        List<Entry> entries = new ArrayList<>();
        for (PostTransactionCommand.EntryLine entryLine : entryLines) {
            AccountEntity accountEntity = accounts.get(entryLine.accountId());
            Account account = accountMapper.toDomain(accountEntity);
            entries.add(Entry.builder()
                    .account(account)
                    .type(entryLine.type())
                    .direction(entryLine.direction())
                    .amount(entryLine.amount())
                    .build());
        }
        return entries;
    }

    private Map<UUID, AccountEntity> loadAccounts(PostTransactionCommand command) {
        Set<UUID> accountIds = command.entries().stream()
                .map(PostTransactionCommand.EntryLine::accountId)
                .collect(Collectors.toSet());
        List<AccountEntity> existingAccounts = accountRepository.findAllByIdInOrderByIdAsc(accountIds);
        if (existingAccounts.size() != accountIds.size()) {
            throw new AccountNotFoundException("Account not found");
        }
        return existingAccounts.stream().collect(Collectors.toMap(AccountEntity::getId, Function.identity()));
    }
}

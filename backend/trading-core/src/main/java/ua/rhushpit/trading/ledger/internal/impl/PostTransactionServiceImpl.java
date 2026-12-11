package ua.rhushpit.trading.ledger.internal.impl;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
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

@Service
public class PostTransactionServiceImpl implements PostTransactionService {

    private final RetryTemplate retryTemplate;
    private final TransactionTemplate transactionTemplate;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionMapper transactionMapper;
    private final AccountMapper accountMapper;

    public PostTransactionServiceImpl(
            TransactionTemplate transactionTemplate,
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            TransactionMapper transactionMapper,
            AccountMapper accountMapper) {
        var policy = RetryPolicy.builder()
                .includes(ObjectOptimisticLockingFailureException.class, DataIntegrityViolationException.class)
                .maxRetries(2)
                .delay(Duration.ofMillis(100))
                .build();
        this.retryTemplate = new RetryTemplate(policy);
        this.transactionTemplate = transactionTemplate;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.transactionMapper = transactionMapper;
        this.accountMapper = accountMapper;
    }

    public PostingResult post(PostTransactionCommand command) throws LedgerException {
        try {
            return retryTemplate.execute(() -> transactionTemplate.execute(_ -> postTransactionally(command)));
        } catch (RetryException ex) {
            if (ex.getLastException() instanceof ObjectOptimisticLockingFailureException) {
                throw new ConcurrencyRetryExhaustedException("Failed after retries", ex.getLastException());
            }
            if (ex.getLastException() instanceof LedgerException ledgerException) {
                throw ledgerException;
            }
            throw new LedgerException("Failed after retries", ex.getLastException());
        }
    }

    private PostingResult postTransactionally(PostTransactionCommand command) throws LedgerException {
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
        accountRepository.saveAll(accounts.values());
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
        List<AccountEntity> existingAccounts = accountRepository.findAllById(accountIds);
        if (existingAccounts.size() != accountIds.size()) {
            throw new AccountNotFoundException("Account not found");
        }
        return existingAccounts.stream().collect(Collectors.toMap(AccountEntity::getId, Function.identity()));
    }
}

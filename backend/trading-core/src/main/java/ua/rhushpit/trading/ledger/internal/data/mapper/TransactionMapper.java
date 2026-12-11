package ua.rhushpit.trading.ledger.internal.data.mapper;

import java.util.List;
import org.springframework.stereotype.Component;
import ua.rhushpit.trading.ledger.internal.data.entity.EntryEntity;
import ua.rhushpit.trading.ledger.internal.data.entity.TransactionEntity;
import ua.rhushpit.trading.ledger.internal.domain.Entry;
import ua.rhushpit.trading.ledger.internal.domain.Transaction;

@Component
public class TransactionMapper {

    public TransactionEntity toEntity(Transaction transaction) {
        TransactionEntity transactionEntity = new TransactionEntity();
        List<EntryEntity> entries =
                transaction.entries().stream().map(this::toEntity).toList();

        transactionEntity.addEntries(entries);
        transactionEntity.setType(transaction.type());
        transactionEntity.setReference(transaction.reference());

        return transactionEntity;
    }

    private EntryEntity toEntity(Entry entry) {
        EntryEntity entryEntity = new EntryEntity();
        entryEntity.setAccountId(entry.account().id());
        entryEntity.setAmount(entry.amount());
        entryEntity.setDirection(entry.direction());
        entryEntity.setType(entry.type());
        return entryEntity;
    }
}

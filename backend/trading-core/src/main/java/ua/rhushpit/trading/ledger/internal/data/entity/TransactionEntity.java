package ua.rhushpit.trading.ledger.internal.data.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.rhushpit.trading.ledger.model.TransactionType;
import ua.rhushpit.trading.shared.data.BaseEntity;

@Entity
@Table(name = "transactions", schema = "ledger")
@Getter
@Setter
@NoArgsConstructor
public class TransactionEntity extends BaseEntity {
    @Column(name = "reference")
    private String reference;

    @Column(name = "type")
    @Enumerated(EnumType.STRING)
    private TransactionType type;

    @OneToMany(cascade = CascadeType.PERSIST, mappedBy = "transaction")
    private List<EntryEntity> entries = new ArrayList<>();

    public List<EntryEntity> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public void addEntries(List<EntryEntity> entries) {
        this.entries.addAll(entries);
        entries.forEach(entry -> entry.setTransaction(this));
    }
}

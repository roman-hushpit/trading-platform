package ua.rhushpit.trading.ledger.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.shared.data.BaseEntity;

@Entity
@Table(name = "accounts", schema = "ledger")
@Getter
@Setter
@NoArgsConstructor
public class AccountEntity extends BaseEntity {
    @Column(name = "owner_id")
    private UUID ownerId;

    @Column(name = "purpose")
    @Enumerated(EnumType.STRING)
    private AccountPurpose purpose;

    @Column(name = "asset_code")
    private String assetCode;

    @Column(name = "balance")
    private long balance;

    @Column(name = "normal_balance")
    @Enumerated(EnumType.STRING)
    private Direction normalBalance;

    @Version
    @Column(name = "version")
    @Setter(AccessLevel.NONE)
    private Long version;
}

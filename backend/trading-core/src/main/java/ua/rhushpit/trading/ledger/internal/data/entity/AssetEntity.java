package ua.rhushpit.trading.ledger.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ua.rhushpit.trading.ledger.model.AssetKind;

@Entity
@Table(name = "assets", schema = "ledger")
@Getter
@Setter
@NoArgsConstructor
public class AssetEntity {
    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "isin")
    private String isin;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private AssetKind kind;

    @Column(name = "scale")
    private Integer scale;
}

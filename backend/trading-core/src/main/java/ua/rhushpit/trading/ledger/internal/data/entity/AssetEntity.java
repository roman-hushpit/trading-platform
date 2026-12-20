package ua.rhushpit.trading.ledger.internal.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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

    @Column(name = "kind")
    private String kind;

    @Column(name = "scale")
    private Integer scale;
}

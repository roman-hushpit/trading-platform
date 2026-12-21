package ua.rhushpit.trading.shared.data;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.springframework.data.domain.Persistable;

@Getter
@MappedSuperclass
public abstract class BaseEntity implements Persistable<UUID> {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "created_at", insertable = false, updatable = false)
    @Generated
    private OffsetDateTime createdAt;

    @Transient
    private boolean isNew = true;

    protected BaseEntity() {}

    protected BaseEntity(UUID preAssignedId) {
        this.id = Objects.requireNonNull(preAssignedId, "id must not be null");
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PrePersist
    protected void onPrePersist() {
        if (this.id == null) {
            this.id = UuidCreator.getTimeOrderedEpoch();
        }
        this.isNew = false;
    }

    @PostLoad
    protected void onPostLoad() {
        this.isNew = false;
    }
}

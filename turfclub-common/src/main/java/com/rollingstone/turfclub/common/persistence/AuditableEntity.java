package com.rollingstone.turfclub.common.persistence;

import java.time.LocalDateTime;

import com.rollingstone.turfclub.common.security.ActorContext;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Version;

/**
 * The six standard columns present on every table of the Turf Club schema.
 * created_at / updated_at are owned by MySQL (defaults + version trigger).
 * version_no is the JPA optimistic lock; the BEFORE UPDATE trigger computes the same value
 * (OLD.version_no + 1) so JPA and the database always agree.
 */
@MappedSuperclass
public abstract class AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", nullable = false, updatable = false, length = 128)
    private String createdBy;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Column(name = "updated_by", nullable = false, length = 128)
    private String updatedBy;

    @Version
    @Column(name = "version_no", nullable = false)
    private Long versionNo;

    @PrePersist
    protected void onCreate() {
        String actor = ActorContext.currentActor();
        this.createdBy = actor;
        this.updatedBy = actor;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedBy = ActorContext.currentActor();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public Long getVersionNo() {
        return versionNo;
    }

    /**
     * Optimistic-lock check for edit forms: the form carries the version it was rendered with;
     * if the row moved on in the meantime the save is rejected.
     */
    public void assertVersion(Long expectedVersion) {
        if (expectedVersion != null && versionNo != null && !expectedVersion.equals(versionNo)) {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(getClass(), id);
        }
    }

    public boolean isNew() {
        return id == null;
    }
}

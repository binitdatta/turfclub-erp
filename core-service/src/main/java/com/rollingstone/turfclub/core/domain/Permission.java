package com.rollingstone.turfclub.core.domain;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** identity_security.permission - fine-grained capability codes (e.g. core.party.manage). */
@Entity
@Table(name = "permission", catalog = "identity_security")
public class Permission extends AuditableEntity {

    @Column(name = "code", nullable = false, length = 90)
    private String code;

    @Column(name = "description", length = 250)
    private String description;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}

package com.rollingstone.turfclub.common.lookup;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Read-only view of financial_gl.gl_account (owned by finance-gl-service) for the finance sub-ledgers (Stage 8):
 * expense accounts of AP lines, revenue accounts of AR lines, the GL account of a bank account.
 */
@Entity(name = "GlAccountRef")
@Immutable
@Table(name = "gl_account", catalog = "financial_gl")
public class GlAccountRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "account_code")
    private String accountCode;

    @Column(name = "name")
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "account_type")
    private String accountType;

    @Column(name = "allow_posting")
    private Boolean allowPosting;

    @Column(name = "active")
    private Boolean active;

    protected GlAccountRef() {
    }

    /** "5500 Stores & maintenance expense" */
    public String getLabel() {
        return accountCode + " " + name;
    }

    public boolean isUsable() {
        return Boolean.TRUE.equals(allowPosting) && Boolean.TRUE.equals(active);
    }

    public Long getId() { return id; }
    public Long getEntityId() { return entityId; }
    public String getAccountCode() { return accountCode; }
    public String getName() { return name; }
    public String getAccountType() { return accountType; }
    public Boolean getAllowPosting() { return allowPosting; }
    public Boolean getActive() { return active; }
}

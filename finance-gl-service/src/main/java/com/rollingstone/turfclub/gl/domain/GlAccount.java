package com.rollingstone.turfclub.gl.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** financial_gl.gl_account - header accounts (allow_posting = false) group posting accounts. */
@Entity
@Table(name = "gl_account", catalog = "financial_gl")
public class GlAccount extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entity_id", nullable = false)
    private LegalEntityRef entity;

    @Column(name = "account_code", nullable = false, length = 40)
    private String accountCode;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "account_type", nullable = false)
    private String accountType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_account_id")
    private GlAccount parent;

    @Column(name = "allow_posting", nullable = false)
    private Boolean allowPosting = Boolean.TRUE;

    @Column(name = "active", nullable = false)
    private Boolean active = Boolean.TRUE;

    public String getLabel() {
        return accountCode + " - " + name;
    }

    public LegalEntityRef getEntity() { return entity; }
    public void setEntity(LegalEntityRef entity) { this.entity = entity; }
    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String accountCode) { this.accountCode = accountCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAccountType() { return accountType; }
    public void setAccountType(AccountType accountType) { this.accountType = accountType.name(); }
    public GlAccount getParent() { return parent; }
    public void setParent(GlAccount parent) { this.parent = parent; }
    public Boolean getAllowPosting() { return allowPosting; }
    public void setAllowPosting(Boolean allowPosting) { this.allowPosting = allowPosting; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}

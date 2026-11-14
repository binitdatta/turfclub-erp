package com.rollingstone.turfclub.treasury.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** treasury.bank_account - one GL cash account per bank account; entity, currency and GL account fixed (trigger). */
@Entity
@Table(name = "bank_account", catalog = "treasury")
public class BankAccount extends AuditableEntity {

    public static final String ACTIVE = "ACTIVE";
    public static final String CLOSED = "CLOSED";

    @Column(name = "entity_id", nullable = false, updatable = false)
    private Long entityId;

    @Column(name = "bank_name", nullable = false, length = 160)
    private String bankName;

    @Column(name = "account_mask", nullable = false, length = 32)
    private String accountMask;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency = "USD";

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gl_account_id", nullable = false, updatable = false)
    private GlAccountRef glAccount;

    @Column(name = "status", nullable = false, length = 24)
    private String status = ACTIVE;

    public boolean isActive() {
        return ACTIVE.equals(status);
    }

    public String getLabel() {
        return bankName + " " + accountMask;
    }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName; }
    public String getAccountMask() { return accountMask; }
    public void setAccountMask(String accountMask) { this.accountMask = accountMask; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public GlAccountRef getGlAccount() { return glAccount; }
    public void setGlAccount(GlAccountRef glAccount) { this.glAccount = glAccount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

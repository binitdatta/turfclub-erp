package com.rollingstone.turfclub.common.lookup;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of treasury.bank_account (owned by treasury-service): which bank a payment or receipt goes through. */
@Entity(name = "BankAccountRef")
@Immutable
@Table(name = "bank_account", catalog = "treasury")
public class BankAccountRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "bank_name")
    private String bankName;

    @Column(name = "account_mask")
    private String accountMask;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency")
    private String currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_account_id")
    private GlAccountRef glAccount;

    @Column(name = "status")
    private String status;

    protected BankAccountRef() {
    }

    /** "Lakeside Commercial Bank - operating ****4821" */
    public String getLabel() {
        return bankName + " " + accountMask;
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public Long getId() { return id; }
    public Long getEntityId() { return entityId; }
    public String getBankName() { return bankName; }
    public String getAccountMask() { return accountMask; }
    public String getCurrency() { return currency; }
    public GlAccountRef getGlAccount() { return glAccount; }
    public String getStatus() { return status; }
}

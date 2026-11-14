package com.rollingstone.turfclub.gl.domain;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** financial_gl.posting_rule - (source module, event code) -> debit / credit account. */
@Entity
@Table(name = "posting_rule", catalog = "financial_gl")
public class PostingRule extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entity_id", nullable = false)
    private LegalEntityRef entity;

    @Column(name = "source_module", nullable = false, length = 50)
    private String sourceModule;

    @Column(name = "event_code", nullable = false, length = 80)
    private String eventCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "debit_account_id", nullable = false)
    private GlAccount debitAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "credit_account_id", nullable = false)
    private GlAccount creditAccount;

    @Column(name = "active", nullable = false)
    private Boolean active = Boolean.TRUE;

    public LegalEntityRef getEntity() { return entity; }
    public void setEntity(LegalEntityRef entity) { this.entity = entity; }
    public String getSourceModule() { return sourceModule; }
    public void setSourceModule(String sourceModule) { this.sourceModule = sourceModule; }
    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode; }
    public GlAccount getDebitAccount() { return debitAccount; }
    public void setDebitAccount(GlAccount debitAccount) { this.debitAccount = debitAccount; }
    public GlAccount getCreditAccount() { return creditAccount; }
    public void setCreditAccount(GlAccount creditAccount) { this.creditAccount = creditAccount; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}

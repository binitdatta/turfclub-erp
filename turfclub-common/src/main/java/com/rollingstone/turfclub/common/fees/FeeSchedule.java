package com.rollingstone.turfclub.common.fees;

import java.math.BigDecimal;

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

/** reference_data.fee_schedule - what a module charges (HORSE / REGISTRATION_FEE = 500.00 USD ...). */
@Entity
@Table(name = "fee_schedule", catalog = "reference_data")
public class FeeSchedule extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entity_id", nullable = false, updatable = false)
    private LegalEntityRef entity;

    @Column(name = "module_code", nullable = false, length = 40, updatable = false)
    private String moduleCode;

    @Column(name = "fee_code", nullable = false, length = 60, updatable = false)
    private String feeCode;

    @Column(name = "description", length = 250)
    private String description;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "active", nullable = false)
    private Boolean active = Boolean.TRUE;

    public LegalEntityRef getEntity() { return entity; }
    public void setEntity(LegalEntityRef entity) { this.entity = entity; }
    public String getModuleCode() { return moduleCode; }
    public void setModuleCode(String moduleCode) { this.moduleCode = moduleCode; }
    public String getFeeCode() { return feeCode; }
    public void setFeeCode(String feeCode) { this.feeCode = feeCode; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}

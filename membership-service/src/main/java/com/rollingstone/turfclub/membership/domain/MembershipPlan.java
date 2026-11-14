package com.rollingstone.turfclub.membership.domain;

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

/** membership.membership_plan - max_guests is SMALLINT UNSIGNED (Short). A fee change applies to renewals raised later. */
@Entity
@Table(name = "membership_plan", catalog = "membership")
public class MembershipPlan extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entity_id", nullable = false, updatable = false)
    private LegalEntityRef entity;

    @Column(name = "code", nullable = false, length = 40, updatable = false)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "annual_fee", nullable = false, precision = 18, scale = 2)
    private BigDecimal annualFee;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "max_guests", nullable = false)
    private Short maxGuests = 0;

    /** "FULL - Full Member" */
    public String getLabel() {
        return code + " - " + name;
    }

    public LegalEntityRef getEntity() { return entity; }
    public void setEntity(LegalEntityRef entity) { this.entity = entity; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getAnnualFee() { return annualFee; }
    public void setAnnualFee(BigDecimal annualFee) { this.annualFee = annualFee; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Short getMaxGuests() { return maxGuests; }
    public void setMaxGuests(Short maxGuests) { this.maxGuests = maxGuests; }
}

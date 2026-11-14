package com.rollingstone.turfclub.procurement.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** procurement.supplier - a party we buy from; only ACTIVE suppliers get purchase orders (trigger). */
@Entity
@Table(name = "supplier", catalog = "procurement")
public class Supplier extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private PartyRef party;

    @Column(name = "supplier_code", nullable = false, length = 50)
    private String supplierCode;

    @Column(name = "payment_terms_days", nullable = false)
    private Short paymentTermsDays = 30;

    @Column(name = "tax_identifier", length = 80)
    private String taxIdentifier;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = SupplierStatus.PENDING.name();

    public boolean is(SupplierStatus s) {
        return s.name().equals(status);
    }

    /** "SUP-0001 Prairie Feed and Grain" */
    public String getLabel() {
        return supplierCode + (party == null ? "" : " " + party.getDisplayName());
    }

    public PartyRef getParty() { return party; }
    public void setParty(PartyRef party) { this.party = party; }
    public String getSupplierCode() { return supplierCode; }
    public void setSupplierCode(String supplierCode) { this.supplierCode = supplierCode; }
    public Short getPaymentTermsDays() { return paymentTermsDays; }
    public void setPaymentTermsDays(Short paymentTermsDays) { this.paymentTermsDays = paymentTermsDays; }
    public String getTaxIdentifier() { return taxIdentifier; }
    public void setTaxIdentifier(String taxIdentifier) { this.taxIdentifier = taxIdentifier; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

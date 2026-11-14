package com.rollingstone.turfclub.ap.domain;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of procurement.supplier (owned by procurement-service). */
@Entity(name = "ApSupplierRef")
@Immutable
@Table(name = "supplier", catalog = "procurement")
public class SupplierRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id")
    private PartyRef party;

    @Column(name = "supplier_code")
    private String supplierCode;

    @Column(name = "payment_terms_days")
    private Short paymentTermsDays;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected SupplierRef() {
    }

    public String getLabel() {
        return supplierCode + (party == null ? "" : " " + party.getDisplayName());
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public Long getId() { return id; }
    public PartyRef getParty() { return party; }
    public String getSupplierCode() { return supplierCode; }
    public Short getPaymentTermsDays() { return paymentTermsDays; }
    public String getStatus() { return status; }
}

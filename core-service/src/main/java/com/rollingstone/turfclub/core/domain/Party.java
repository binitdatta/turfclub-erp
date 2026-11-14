package com.rollingstone.turfclub.core.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * enterprise_core.party - the shared person/organisation record reused by members, owners,
 * jockeys, trainers, vets, suppliers, customers and employees.
 * party_type / status are MySQL ENUMs: mapped as CHAR text (that is how Connector/J reports ENUM)
 * and validated against {@link PartyType} / {@link PartyStatus} in the service layer.
 */
@Entity
@Table(name = "party", catalog = "enterprise_core")
public class Party extends AuditableEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "party_type", nullable = false)
    private String partyType;

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    @Column(name = "external_ref", length = 80)
    private String externalRef;

    @Column(name = "email", length = 254)
    private String email;

    @Column(name = "phone", length = 40)
    private String phone;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = PartyStatus.ACTIVE.name();

    public PartyType getPartyTypeEnum() {
        return partyType == null ? null : PartyType.valueOf(partyType);
    }

    public String getPartyType() {
        return partyType;
    }

    public void setPartyType(PartyType partyType) {
        this.partyType = partyType.name();
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getExternalRef() {
        return externalRef;
    }

    public void setExternalRef(String externalRef) {
        this.externalRef = externalRef;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(PartyStatus status) {
        this.status = status.name();
    }
}

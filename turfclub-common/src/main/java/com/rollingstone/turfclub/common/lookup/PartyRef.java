package com.rollingstone.turfclub.common.lookup;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Read-only view of enterprise_core.party for pickers in every module.
 * Only the core service writes parties (through its own Party entity).
 */
@Entity(name = "PartyRef")
@Immutable
@Table(name = "party", catalog = "enterprise_core")
public class PartyRef {

    @Id
    @Column(name = "id")
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "party_type")
    private String partyType;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "external_ref")
    private String externalRef;

    @Column(name = "email")
    private String email;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected PartyRef() {
    }

    public Long getId() {
        return id;
    }

    public String getPartyType() {
        return partyType;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getExternalRef() {
        return externalRef;
    }

    public String getEmail() {
        return email;
    }

    public String getStatus() {
        return status;
    }

    /** "Blue Ridge Bloodstock LLC (OWN-0001)" */
    public String getLabel() {
        return externalRef == null ? displayName : displayName + " (" + externalRef + ")";
    }
}

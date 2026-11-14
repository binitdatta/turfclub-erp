package com.rollingstone.turfclub.participant.domain;

import java.time.LocalDate;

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

/**
 * racing_participants.participant_license. (issuing_authority, license_no) is unique; a party holds
 * at most one ACTIVE licence of a type for any date (trg_participant_license_overlap_*).
 */
@Entity
@Table(name = "participant_license", catalog = "racing_participants")
public class ParticipantLicense extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private PartyRef party;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "license_type", nullable = false, updatable = false)
    private String licenseType;

    @Column(name = "license_no", nullable = false, length = 70)
    private String licenseNo;

    @Column(name = "issuing_authority", nullable = false, length = 140)
    private String issuingAuthority;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = LicenceStatus.ACTIVE.name();

    public LicenceType typeEnum() {
        return LicenceType.valueOf(licenseType);
    }

    public LicenceStatus statusEnum() {
        return LicenceStatus.valueOf(status);
    }

    /** ACTIVE and the date inside valid_from..valid_to. */
    public boolean isValidOn(LocalDate day) {
        return LicenceStatus.ACTIVE.name().equals(status) && !validFrom.isAfter(day) && !validTo.isBefore(day);
    }

    public boolean isExpiringWithin(LocalDate today, int days) {
        return LicenceStatus.ACTIVE.name().equals(status) && !validTo.isBefore(today) && !validTo.isAfter(today.plusDays(days));
    }

    public long daysLeft(LocalDate today) {
        return java.time.temporal.ChronoUnit.DAYS.between(today, validTo);
    }

    public PartyRef getParty() { return party; }
    public void setParty(PartyRef party) { this.party = party; }
    public String getLicenseType() { return licenseType; }
    public void setLicenseType(String licenseType) { this.licenseType = licenseType; }
    public String getLicenseNo() { return licenseNo; }
    public void setLicenseNo(String licenseNo) { this.licenseNo = licenseNo; }
    public String getIssuingAuthority() { return issuingAuthority; }
    public void setIssuingAuthority(String issuingAuthority) { this.issuingAuthority = issuingAuthority; }
    public LocalDate getValidFrom() { return validFrom; }
    public void setValidFrom(LocalDate validFrom) { this.validFrom = validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public void setValidTo(LocalDate validTo) { this.validTo = validTo; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

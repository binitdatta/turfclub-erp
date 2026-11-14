package com.rollingstone.turfclub.participant.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.participant.domain.ParticipantLicense;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class LicenceForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the licence holder")
    private Long partyId;

    @NotBlank(message = "Select the licence type")
    private String licenseType;

    @NotBlank
    @Size(max = 70)
    private String licenseNo;

    @NotBlank(message = "Select the issuing authority")
    @Size(max = 140)
    private String issuingAuthority;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate validFrom;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate validTo;

    @AssertTrue(message = "Valid-to must be on or after valid-from")
    public boolean isDatesValid() {
        return validFrom == null || validTo == null || !validTo.isBefore(validFrom);
    }

    public static LicenceForm from(ParticipantLicense l) {
        LicenceForm f = new LicenceForm();
        f.id = l.getId();
        f.versionNo = l.getVersionNo();
        f.partyId = l.getParty().getId();
        f.licenseType = l.getLicenseType();
        f.licenseNo = l.getLicenseNo();
        f.issuingAuthority = l.getIssuingAuthority();
        f.validFrom = l.getValidFrom();
        f.validTo = l.getValidTo();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
    public String getLicenseType() { return licenseType; }
    public void setLicenseType(String licenseType) { this.licenseType = licenseType; }
    public String getLicenseNo() { return licenseNo; }
    public void setLicenseNo(String licenseNo) { this.licenseNo = licenseNo == null ? null : licenseNo.trim().toUpperCase(java.util.Locale.ROOT); }
    public String getIssuingAuthority() { return issuingAuthority; }
    public void setIssuingAuthority(String issuingAuthority) { this.issuingAuthority = issuingAuthority; }
    public LocalDate getValidFrom() { return validFrom; }
    public void setValidFrom(LocalDate validFrom) { this.validFrom = validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public void setValidTo(LocalDate validTo) { this.validTo = validTo; }
}

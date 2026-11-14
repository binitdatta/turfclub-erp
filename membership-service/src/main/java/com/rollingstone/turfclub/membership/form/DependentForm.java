package com.rollingstone.turfclub.membership.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class DependentForm {

    @NotNull(message = "Select the dependent (Core > Parties)")
    private Long partyId;

    @NotBlank(message = "Select the relationship")
    private String relationship;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate accessUntil;

    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
    public String getRelationship() { return relationship; }
    public void setRelationship(String relationship) { this.relationship = relationship; }
    public LocalDate getAccessUntil() { return accessUntil; }
    public void setAccessUntil(LocalDate accessUntil) { this.accessUntil = accessUntil; }
}

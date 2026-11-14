package com.rollingstone.turfclub.horse.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

public class OwnershipRowForm {

    private Long ownerPartyId;

    @DecimalMin(value = "0.0001", message = "Share must be greater than 0")
    @DecimalMax(value = "100", message = "Share cannot exceed 100")
    @Digits(integer = 3, fraction = 4, message = "Up to 4 decimals, e.g. 33.3333")
    private BigDecimal ownershipPct;

    public OwnershipRowForm() {
    }

    public OwnershipRowForm(Long ownerPartyId, BigDecimal ownershipPct) {
        this.ownerPartyId = ownerPartyId;
        this.ownershipPct = ownershipPct;
    }

    public boolean isBlank() {
        return ownerPartyId == null && ownershipPct == null;
    }

    public Long getOwnerPartyId() { return ownerPartyId; }
    public void setOwnerPartyId(Long ownerPartyId) { this.ownerPartyId = ownerPartyId; }
    public BigDecimal getOwnershipPct() { return ownershipPct; }
    public void setOwnershipPct(BigDecimal ownershipPct) { this.ownershipPct = ownershipPct; }
}

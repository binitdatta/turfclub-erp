package com.rollingstone.turfclub.participant.form;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.participant.domain.JockeyContract;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public class ContractForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the jockey")
    private Long jockeyPartyId;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate = LocalDate.now();

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @NotNull
    @DecimalMin(value = "0.00", message = "Base fee cannot be negative")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal baseFee = BigDecimal.ZERO;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "3-letter ISO currency code")
    private String currency = "USD";

    @AssertTrue(message = "End date must be on or after the start date")
    public boolean isDatesValid() {
        return startDate == null || endDate == null || !endDate.isBefore(startDate);
    }

    public static ContractForm from(JockeyContract c) {
        ContractForm f = new ContractForm();
        f.id = c.getId();
        f.versionNo = c.getVersionNo();
        f.jockeyPartyId = c.getJockey().getId();
        f.entityId = c.getEntity().getId();
        f.startDate = c.getStartDate();
        f.endDate = c.getEndDate();
        f.baseFee = c.getBaseFee();
        f.currency = c.getCurrency();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getJockeyPartyId() { return jockeyPartyId; }
    public void setJockeyPartyId(Long jockeyPartyId) { this.jockeyPartyId = jockeyPartyId; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public BigDecimal getBaseFee() { return baseFee; }
    public void setBaseFee(BigDecimal baseFee) { this.baseFee = baseFee; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency == null ? null : currency.trim().toUpperCase(java.util.Locale.ROOT); }
}

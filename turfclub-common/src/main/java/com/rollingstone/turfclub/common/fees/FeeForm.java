package com.rollingstone.turfclub.common.fees;

import java.math.BigDecimal;
import java.util.Locale;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class FeeForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 40)
    private String moduleCode;

    @NotBlank
    @Size(max = 60)
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "UPPER_SNAKE_CASE, e.g. LICENCE_JOCKEY")
    private String feeCode;

    @Size(max = 250)
    private String description;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "3-letter ISO currency code")
    private String currency = "USD";

    @NotNull
    @DecimalMin(value = "0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal amount;

    private boolean active = true;

    public static FeeForm from(FeeSchedule fee) {
        FeeForm f = new FeeForm();
        f.id = fee.getId();
        f.versionNo = fee.getVersionNo();
        f.entityId = fee.getEntity().getId();
        f.moduleCode = fee.getModuleCode();
        f.feeCode = fee.getFeeCode();
        f.description = fee.getDescription();
        f.currency = fee.getCurrency();
        f.amount = fee.getAmount();
        f.active = Boolean.TRUE.equals(fee.getActive());
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getModuleCode() { return moduleCode; }
    public void setModuleCode(String moduleCode) { this.moduleCode = moduleCode; }
    public String getFeeCode() { return feeCode; }
    public void setFeeCode(String feeCode) { this.feeCode = feeCode == null ? null : feeCode.trim().toUpperCase(Locale.ROOT); }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency == null ? null : currency.trim().toUpperCase(Locale.ROOT); }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}

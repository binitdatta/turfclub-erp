package com.rollingstone.turfclub.membership.form;

import java.math.BigDecimal;
import java.util.Locale;

import com.rollingstone.turfclub.membership.domain.MembershipPlan;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class PlanForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 40)
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "UPPER_SNAKE_CASE, e.g. FULL")
    private String code;

    @NotBlank
    @Size(max = 120)
    private String name;

    @NotNull
    @DecimalMin(value = "0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal annualFee;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "3-letter ISO currency code")
    private String currency = "USD";

    @NotNull
    @Min(0)
    @Max(50)
    private Integer maxGuests = 0;

    public static PlanForm from(MembershipPlan p) {
        PlanForm f = new PlanForm();
        f.id = p.getId();
        f.versionNo = p.getVersionNo();
        f.entityId = p.getEntity().getId();
        f.code = p.getCode();
        f.name = p.getName();
        f.annualFee = p.getAnnualFee();
        f.currency = p.getCurrency();
        f.maxGuests = p.getMaxGuests() == null ? 0 : p.getMaxGuests().intValue();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code == null ? null : code.trim().toUpperCase(Locale.ROOT); }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getAnnualFee() { return annualFee; }
    public void setAnnualFee(BigDecimal annualFee) { this.annualFee = annualFee; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Integer getMaxGuests() { return maxGuests; }
    public void setMaxGuests(Integer maxGuests) { this.maxGuests = maxGuests; }
}

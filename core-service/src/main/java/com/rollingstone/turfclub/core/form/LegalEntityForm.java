package com.rollingstone.turfclub.core.form;

import com.rollingstone.turfclub.core.domain.LegalEntity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class LegalEntityForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 24)
    @Pattern(regexp = "^[A-Z0-9][A-Z0-9_-]*$", message = "Upper-case letters, digits, '-' or '_'")
    private String code;

    @NotBlank
    @Size(max = 180)
    private String name;

    @Size(max = 60)
    private String taxIdentifier;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "ISO 4217 code, e.g. USD")
    private String baseCurrency;

    private boolean active = true;

    public static LegalEntityForm from(LegalEntity e) {
        LegalEntityForm f = new LegalEntityForm();
        f.id = e.getId();
        f.versionNo = e.getVersionNo();
        f.code = e.getCode();
        f.name = e.getName();
        f.taxIdentifier = e.getTaxIdentifier();
        f.baseCurrency = e.getBaseCurrency();
        f.active = Boolean.TRUE.equals(e.getActive());
        return f;
    }

    public void applyTo(LegalEntity e) {
        if (e.isNew()) {
            e.setCode(code);
        }
        e.setName(name);
        e.setTaxIdentifier(taxIdentifier);
        e.setBaseCurrency(baseCurrency);
        e.setActive(active);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code == null ? null : code.toUpperCase(java.util.Locale.ROOT); }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTaxIdentifier() { return taxIdentifier; }
    public void setTaxIdentifier(String taxIdentifier) { this.taxIdentifier = taxIdentifier; }
    public String getBaseCurrency() { return baseCurrency; }
    public void setBaseCurrency(String baseCurrency) { this.baseCurrency = baseCurrency; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}

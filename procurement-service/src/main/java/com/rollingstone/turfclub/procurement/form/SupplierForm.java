package com.rollingstone.turfclub.procurement.form;

import com.rollingstone.turfclub.procurement.domain.Supplier;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class SupplierForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the supplier's party (organisation)")
    private Long partyId;

    @NotBlank
    @Size(max = 50)
    private String supplierCode;

    @NotNull
    @Min(0)
    @Max(365)
    private Integer paymentTermsDays = 30;

    @Size(max = 80)
    private String taxIdentifier;

    public static SupplierForm from(Supplier s) {
        SupplierForm f = new SupplierForm();
        f.id = s.getId();
        f.versionNo = s.getVersionNo();
        f.partyId = s.getParty().getId();
        f.supplierCode = s.getSupplierCode();
        f.paymentTermsDays = s.getPaymentTermsDays() == null ? 30 : s.getPaymentTermsDays().intValue();
        f.taxIdentifier = s.getTaxIdentifier();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
    public String getSupplierCode() { return supplierCode; }
    public void setSupplierCode(String supplierCode) { this.supplierCode = supplierCode; }
    public Integer getPaymentTermsDays() { return paymentTermsDays; }
    public void setPaymentTermsDays(Integer paymentTermsDays) { this.paymentTermsDays = paymentTermsDays; }
    public String getTaxIdentifier() { return taxIdentifier; }
    public void setTaxIdentifier(String taxIdentifier) { this.taxIdentifier = taxIdentifier; }
}

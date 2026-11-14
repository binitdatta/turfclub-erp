package com.rollingstone.turfclub.core.form;

import com.rollingstone.turfclub.core.domain.PartyAddress;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class PartyAddressForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 30)
    private String addressType;

    @NotBlank
    @Size(max = 180)
    private String line1;

    @NotBlank
    @Size(max = 100)
    private String city;

    @Size(max = 100)
    private String region;

    @Size(max = 24)
    private String postalCode;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{2}$", message = "ISO 3166 alpha-2, e.g. US")
    private String countryCode;

    private boolean primaryAddress;

    public static PartyAddressForm from(PartyAddress a) {
        PartyAddressForm f = new PartyAddressForm();
        f.id = a.getId();
        f.versionNo = a.getVersionNo();
        f.addressType = a.getAddressType();
        f.line1 = a.getLine1();
        f.city = a.getCity();
        f.region = a.getRegion();
        f.postalCode = a.getPostalCode();
        f.countryCode = a.getCountryCode();
        f.primaryAddress = Boolean.TRUE.equals(a.getPrimaryAddress());
        return f;
    }

    public void applyTo(PartyAddress a) {
        a.setAddressType(addressType);
        a.setLine1(line1);
        a.setCity(city);
        a.setRegion(region);
        a.setPostalCode(postalCode);
        a.setCountryCode(countryCode);
        a.setPrimaryAddress(primaryAddress);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getAddressType() { return addressType; }
    public void setAddressType(String addressType) { this.addressType = addressType; }
    public String getLine1() { return line1; }
    public void setLine1(String line1) { this.line1 = line1; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
    public boolean isPrimaryAddress() { return primaryAddress; }
    public void setPrimaryAddress(boolean primaryAddress) { this.primaryAddress = primaryAddress; }
}

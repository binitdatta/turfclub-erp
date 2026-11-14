package com.rollingstone.turfclub.core.form;

import com.rollingstone.turfclub.core.domain.Party;
import com.rollingstone.turfclub.core.domain.PartyStatus;
import com.rollingstone.turfclub.core.domain.PartyType;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class PartyForm {

    private Long id;
    private Long versionNo;

    @NotNull
    private PartyType partyType = PartyType.PERSON;

    @NotBlank
    @Size(max = 200)
    private String displayName;

    @Size(max = 80)
    private String externalRef;

    @Email
    @Size(max = 254)
    private String email;

    @Size(max = 40)
    private String phone;

    @NotNull
    private PartyStatus status = PartyStatus.ACTIVE;

    public static PartyForm from(Party p) {
        PartyForm f = new PartyForm();
        f.id = p.getId();
        f.versionNo = p.getVersionNo();
        f.partyType = PartyType.valueOf(p.getPartyType());
        f.displayName = p.getDisplayName();
        f.externalRef = p.getExternalRef();
        f.email = p.getEmail();
        f.phone = p.getPhone();
        f.status = PartyStatus.valueOf(p.getStatus());
        return f;
    }

    public void applyTo(Party p) {
        p.setPartyType(partyType);
        p.setDisplayName(displayName);
        p.setExternalRef(externalRef);
        p.setEmail(email);
        p.setPhone(phone);
        p.setStatus(status);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public PartyType getPartyType() { return partyType; }
    public void setPartyType(PartyType partyType) { this.partyType = partyType; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getExternalRef() { return externalRef; }
    public void setExternalRef(String externalRef) { this.externalRef = externalRef; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public PartyStatus getStatus() { return status; }
    public void setStatus(PartyStatus status) { this.status = status; }
}

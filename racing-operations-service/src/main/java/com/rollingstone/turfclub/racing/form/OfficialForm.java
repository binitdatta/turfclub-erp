package com.rollingstone.turfclub.racing.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class OfficialForm {

    @NotNull(message = "Select the official")
    private Long officialPartyId;

    @NotBlank(message = "Select the role")
    private String roleCode;

    public Long getOfficialPartyId() { return officialPartyId; }
    public void setOfficialPartyId(Long officialPartyId) { this.officialPartyId = officialPartyId; }
    public String getRoleCode() { return roleCode; }
    public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
}

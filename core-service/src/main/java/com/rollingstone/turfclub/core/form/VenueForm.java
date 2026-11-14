package com.rollingstone.turfclub.core.form;

import com.rollingstone.turfclub.core.domain.Venue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class VenueForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the owning legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 30)
    @Pattern(regexp = "^[A-Z0-9][A-Z0-9_-]*$", message = "Upper-case letters, digits, '-' or '_'")
    private String code;

    @NotBlank
    @Size(max = 180)
    private String name;

    @NotBlank
    @Size(max = 64)
    private String timezoneName;

    @Size(max = 400)
    private String address;

    public static VenueForm from(Venue v) {
        VenueForm f = new VenueForm();
        f.id = v.getId();
        f.versionNo = v.getVersionNo();
        f.entityId = v.getEntity().getId();
        f.code = v.getCode();
        f.name = v.getName();
        f.timezoneName = v.getTimezoneName();
        f.address = v.getAddress();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code == null ? null : code.toUpperCase(java.util.Locale.ROOT); }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTimezoneName() { return timezoneName; }
    public void setTimezoneName(String timezoneName) { this.timezoneName = timezoneName; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
}

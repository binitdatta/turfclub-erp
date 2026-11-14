package com.rollingstone.turfclub.hospitality.form;

import com.rollingstone.turfclub.hospitality.domain.Outlet;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class OutletForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the venue")
    private Long venueId;

    @NotBlank
    @Size(max = 30)
    @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_-]*$", message = "Letters, digits, - and _ (e.g. GRILL)")
    private String code;

    @NotBlank
    @Size(max = 160)
    private String name;

    @NotBlank
    private String outletType = "RESTAURANT";

    @NotNull
    @Min(1)
    @Max(100000)
    private Integer capacity;

    public static OutletForm from(Outlet o) {
        OutletForm f = new OutletForm();
        f.id = o.getId();
        f.versionNo = o.getVersionNo();
        f.venueId = o.getVenue().getId();
        f.code = o.getCode();
        f.name = o.getName();
        f.outletType = o.getOutletType();
        f.capacity = o.getCapacity();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getVenueId() { return venueId; }
    public void setVenueId(Long venueId) { this.venueId = venueId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getOutletType() { return outletType; }
    public void setOutletType(String outletType) { this.outletType = outletType; }
    public Integer getCapacity() { return capacity; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }
}

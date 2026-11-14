package com.rollingstone.turfclub.hospitality.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class TableForm {

    private Long id;
    private Long versionNo;

    @NotBlank(message = "Enter the table code")
    @Size(max = 30)
    private String tableCode;

    @NotNull(message = "Enter the seats")
    @Min(1)
    @Max(500)
    private Integer seatCount;

    private boolean active = true;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getTableCode() { return tableCode; }
    public void setTableCode(String tableCode) { this.tableCode = tableCode; }
    public Integer getSeatCount() { return seatCount; }
    public void setSeatCount(Integer seatCount) { this.seatCount = seatCount; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}

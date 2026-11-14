package com.rollingstone.turfclub.core.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CalendarDayForm {

    @NotNull
    private Long id;
    private Long versionNo;
    private boolean openForBusiness;

    @Size(max = 250)
    private String notes;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public boolean isOpenForBusiness() { return openForBusiness; }
    public void setOpenForBusiness(boolean openForBusiness) { this.openForBusiness = openForBusiness; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}

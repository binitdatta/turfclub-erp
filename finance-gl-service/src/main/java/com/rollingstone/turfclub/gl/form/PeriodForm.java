package com.rollingstone.turfclub.gl.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.gl.domain.FiscalPeriod;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class PeriodForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 20)
    private String periodCode;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @AssertTrue(message = "End date must be on or after the start date")
    public boolean isRangeValid() {
        return startDate == null || endDate == null || !endDate.isBefore(startDate);
    }

    public static PeriodForm from(FiscalPeriod p) {
        PeriodForm f = new PeriodForm();
        f.id = p.getId();
        f.versionNo = p.getVersionNo();
        f.entityId = p.getEntity().getId();
        f.periodCode = p.getPeriodCode();
        f.startDate = p.getStartDate();
        f.endDate = p.getEndDate();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getPeriodCode() { return periodCode; }
    public void setPeriodCode(String periodCode) { this.periodCode = periodCode; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
}

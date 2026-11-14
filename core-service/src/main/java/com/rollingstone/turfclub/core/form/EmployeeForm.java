package com.rollingstone.turfclub.core.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.core.domain.Employee;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class EmployeeForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Pick the person (party) being employed")
    private Long partyId;

    @NotNull(message = "Select the employing legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 32)
    private String employeeNo;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @NotBlank
    @Size(max = 24)
    private String status = "ACTIVE";

    @AssertTrue(message = "End date must be on or after the start date")
    public boolean isDateRangeValid() {
        return startDate == null || endDate == null || !endDate.isBefore(startDate);
    }

    public static EmployeeForm from(Employee e) {
        EmployeeForm f = new EmployeeForm();
        f.id = e.getId();
        f.versionNo = e.getVersionNo();
        f.partyId = e.getParty().getId();
        f.entityId = e.getEntity().getId();
        f.employeeNo = e.getEmployeeNo();
        f.startDate = e.getStartDate();
        f.endDate = e.getEndDate();
        f.status = e.getStatus();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getEmployeeNo() { return employeeNo; }
    public void setEmployeeNo(String employeeNo) { this.employeeNo = employeeNo; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

package com.rollingstone.turfclub.horse.form;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.horse.domain.HorseMedicalRecord;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public class MedicalRecordForm {

    private Long id;
    private Long versionNo;

    @NotBlank(message = "Select the record type")
    @Size(max = 60)
    private String recordType;

    private Long veterinarianPartyId;

    @NotNull
    @PastOrPresent(message = "Recorded date cannot be in the future")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate recordedOn = LocalDate.now();

    @Size(max = 20000)
    private String notes;

    /** HTML datetime-local value, e.g. 2026-11-02T18:00 (UTC). */
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime withdrawalUntil;

    @AssertTrue(message = "Withdrawal must end after the recorded date")
    public boolean isWithdrawalAfterRecord() {
        return withdrawalUntil == null || recordedOn == null || withdrawalUntil.isAfter(recordedOn.atStartOfDay());
    }

    public static MedicalRecordForm from(HorseMedicalRecord m) {
        MedicalRecordForm f = new MedicalRecordForm();
        f.id = m.getId();
        f.versionNo = m.getVersionNo();
        f.recordType = m.getRecordType();
        f.veterinarianPartyId = m.getVeterinarian() == null ? null : m.getVeterinarian().getId();
        f.recordedOn = m.getRecordedOn();
        f.notes = m.getNotes();
        f.withdrawalUntil = m.getWithdrawalUntil();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getRecordType() { return recordType; }
    public void setRecordType(String recordType) { this.recordType = recordType; }
    public Long getVeterinarianPartyId() { return veterinarianPartyId; }
    public void setVeterinarianPartyId(Long veterinarianPartyId) { this.veterinarianPartyId = veterinarianPartyId; }
    public LocalDate getRecordedOn() { return recordedOn; }
    public void setRecordedOn(LocalDate recordedOn) { this.recordedOn = recordedOn; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LocalDateTime getWithdrawalUntil() { return withdrawalUntil; }
    public void setWithdrawalUntil(LocalDateTime withdrawalUntil) { this.withdrawalUntil = withdrawalUntil; }
}

package com.rollingstone.turfclub.participant.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/** Assign (or change) the trainer of a horse from a start date. */
public class AssignmentForm {

    @NotNull(message = "Select the horse")
    private Long horseId;

    @NotNull(message = "Select the trainer")
    private Long trainerPartyId;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate = LocalDate.now();

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @AssertTrue(message = "End date must be on or after the start date")
    public boolean isDatesValid() {
        return startDate == null || endDate == null || !endDate.isBefore(startDate);
    }

    public Long getHorseId() { return horseId; }
    public void setHorseId(Long horseId) { this.horseId = horseId; }
    public Long getTrainerPartyId() { return trainerPartyId; }
    public void setTrainerPartyId(Long trainerPartyId) { this.trainerPartyId = trainerPartyId; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
}

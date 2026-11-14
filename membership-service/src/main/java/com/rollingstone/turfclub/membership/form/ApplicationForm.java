package com.rollingstone.turfclub.membership.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.NotNull;

/** New membership application: who (a party from Core), which plan, from when. */
public class ApplicationForm {

    @NotNull(message = "Select the applicant (Core > Parties)")
    private Long partyId;

    @NotNull(message = "Select the plan")
    private Long planId;

    @NotNull(message = "Enter the joining date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate joinedOn;

    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
    public Long getPlanId() { return planId; }
    public void setPlanId(Long planId) { this.planId = planId; }
    public LocalDate getJoinedOn() { return joinedOn; }
    public void setJoinedOn(LocalDate joinedOn) { this.joinedOn = joinedOn; }
}

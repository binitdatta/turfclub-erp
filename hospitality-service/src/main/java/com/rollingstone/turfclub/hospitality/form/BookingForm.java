package com.rollingstone.turfclub.hospitality.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Places at an event for a member (with guests) or for another party. */
public class BookingForm {

    private Long memberId;
    private Long partyId;

    @NotNull(message = "Enter the number of attendees")
    @Min(1)
    @Max(1000)
    private Integer attendees = 1;

    public Long getMemberId() { return memberId; }
    public void setMemberId(Long memberId) { this.memberId = memberId; }
    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
    public Integer getAttendees() { return attendees; }
    public void setAttendees(Integer attendees) { this.attendees = attendees; }
}

package com.rollingstone.turfclub.hospitality.form;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Table reservation (venue local time). Table blank = the smallest free table that fits. */
public class ReservationForm {

    @NotNull(message = "Select the outlet")
    private Long outletId;

    @NotNull(message = "Enter the date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate date;

    @NotNull(message = "Enter the time")
    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime time;

    @Min(15)
    @Max(720)
    private Integer minutes;

    @NotNull(message = "Enter the party size")
    @Min(1)
    @Max(500)
    private Integer partySize = 2;

    private Long tableId;
    private Long memberId;
    private Long guestPartyId;

    public Long getOutletId() { return outletId; }
    public void setOutletId(Long outletId) { this.outletId = outletId; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public LocalTime getTime() { return time; }
    public void setTime(LocalTime time) { this.time = time; }
    public Integer getMinutes() { return minutes; }
    public void setMinutes(Integer minutes) { this.minutes = minutes; }
    public Integer getPartySize() { return partySize; }
    public void setPartySize(Integer partySize) { this.partySize = partySize; }
    public Long getTableId() { return tableId; }
    public void setTableId(Long tableId) { this.tableId = tableId; }
    public Long getMemberId() { return memberId; }
    public void setMemberId(Long memberId) { this.memberId = memberId; }
    public Long getGuestPartyId() { return guestPartyId; }
    public void setGuestPartyId(Long guestPartyId) { this.guestPartyId = guestPartyId; }
}

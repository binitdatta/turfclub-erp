package com.rollingstone.turfclub.hospitality.form;

import jakarta.validation.constraints.NotNull;

/** Opens a bill at an outlet, optionally for a seated reservation and / or a member. */
public class OrderForm {

    @NotNull(message = "Select the outlet")
    private Long outletId;

    private Long reservationId;
    private Long memberId;

    public Long getOutletId() { return outletId; }
    public void setOutletId(Long outletId) { this.outletId = outletId; }
    public Long getReservationId() { return reservationId; }
    public void setReservationId(Long reservationId) { this.reservationId = reservationId; }
    public Long getMemberId() { return memberId; }
    public void setMemberId(Long memberId) { this.memberId = memberId; }
}

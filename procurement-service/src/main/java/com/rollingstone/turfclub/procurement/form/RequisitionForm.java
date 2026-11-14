package com.rollingstone.turfclub.procurement.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.NotNull;

/** New requisition (empty, or filled from the inventory reorder report). */
public class RequisitionForm {

    @NotNull(message = "Select who requests the goods")
    private Long requesterPartyId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate requestedOn;

    /** true: one line per item at or below its reorder point, with the suggested quantity */
    private boolean fromReorder;

    public Long getRequesterPartyId() { return requesterPartyId; }
    public void setRequesterPartyId(Long requesterPartyId) { this.requesterPartyId = requesterPartyId; }
    public LocalDate getRequestedOn() { return requestedOn; }
    public void setRequestedOn(LocalDate requestedOn) { this.requestedOn = requestedOn; }
    public boolean isFromReorder() { return fromReorder; }
    public void setFromReorder(boolean fromReorder) { this.fromReorder = fromReorder; }
}

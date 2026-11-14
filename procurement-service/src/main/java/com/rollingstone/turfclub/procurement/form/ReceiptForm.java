package com.rollingstone.turfclub.procurement.form;

import jakarta.validation.constraints.NotNull;

/** Start a goods receipt for an order: one line per outstanding order line, all into one location (changeable). */
public class ReceiptForm {

    @NotNull(message = "Select who received the goods")
    private Long receivedByPartyId;

    @NotNull(message = "Select the stock location")
    private Long locationId;

    public Long getReceivedByPartyId() { return receivedByPartyId; }
    public void setReceivedByPartyId(Long receivedByPartyId) { this.receivedByPartyId = receivedByPartyId; }
    public Long getLocationId() { return locationId; }
    public void setLocationId(Long locationId) { this.locationId = locationId; }
}

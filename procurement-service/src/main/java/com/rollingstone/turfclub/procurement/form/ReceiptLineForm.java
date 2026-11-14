package com.rollingstone.turfclub.procurement.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** Change one DRAFT receipt line: what arrived, what is accepted into stock, and where. */
public class ReceiptLineForm {

    @NotNull
    private Long lineId;

    private Long versionNo;

    @NotNull(message = "Enter the quantity received")
    @DecimalMin(value = "0.001", message = "The quantity received must be positive")
    @Digits(integer = 15, fraction = 3)
    private BigDecimal receivedQty;

    @NotNull(message = "Enter the quantity accepted")
    @DecimalMin(value = "0.000")
    @Digits(integer = 15, fraction = 3)
    private BigDecimal acceptedQty;

    @NotNull(message = "Select the stock location")
    private Long locationId;

    public Long getLineId() { return lineId; }
    public void setLineId(Long lineId) { this.lineId = lineId; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public BigDecimal getReceivedQty() { return receivedQty; }
    public void setReceivedQty(BigDecimal receivedQty) { this.receivedQty = receivedQty; }
    public BigDecimal getAcceptedQty() { return acceptedQty; }
    public void setAcceptedQty(BigDecimal acceptedQty) { this.acceptedQty = acceptedQty; }
    public Long getLocationId() { return locationId; }
    public void setLocationId(Long locationId) { this.locationId = locationId; }
}

package com.rollingstone.turfclub.hospitality.domain;

/** hospitality.pos_order.status: OPEN (lines editable) --submit--> SUBMITTED --pay--> PAID; OPEN / SUBMITTED --void--> VOID. */
public enum OrderStatus {
    OPEN, SUBMITTED, PAID, VOID
}

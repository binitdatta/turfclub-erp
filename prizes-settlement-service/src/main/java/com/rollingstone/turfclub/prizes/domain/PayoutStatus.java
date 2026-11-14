package com.rollingstone.turfclub.prizes.domain;

/** prizes_settlement.ticket_payout.status: PENDING --approve--> APPROVED --pay--> PAID; PENDING / APPROVED --cancel--> CANCELLED. */
public enum PayoutStatus {
    PENDING, APPROVED, PAID, CANCELLED
}

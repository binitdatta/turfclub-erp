package com.rollingstone.turfclub.wagering.domain;

/**
 * wagering.wager_ticket.status: ISSUED at sale; settlement makes it WON, LOST or REFUNDED (scratched selection,
 * no winning ticket in the pool); a void pool refunds it (REFUNDED); a WON ticket becomes PAID when
 * prizes-settlement-service pays it at the window.
 */
public enum TicketStatus {
    ISSUED, WON, LOST, PAID, REFUNDED, VOID
}

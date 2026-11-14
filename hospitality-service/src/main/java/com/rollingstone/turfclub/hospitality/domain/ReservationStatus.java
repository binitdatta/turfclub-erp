package com.rollingstone.turfclub.hospitality.domain;

/**
 * hospitality.reservation.status: HELD --confirm--> CONFIRMED --seat--> SEATED --complete--> COMPLETED;
 * HELD / CONFIRMED --cancel--> CANCELLED, --no show--> NO_SHOW. HELD, CONFIRMED and SEATED block the table.
 */
public enum ReservationStatus {
    HELD, CONFIRMED, SEATED, COMPLETED, CANCELLED, NO_SHOW;

    public static boolean blocksTable(String status) {
        return HELD.name().equals(status) || CONFIRMED.name().equals(status) || SEATED.name().equals(status);
    }
}

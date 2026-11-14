package com.rollingstone.turfclub.hospitality.domain;

/**
 * hospitality.event_booking.status (reference data EVENT_BOOKING_STATUS): PENDING (places held) --confirm (charged,
 * EVENT_BOOKING)--> CONFIRMED --attended--> ATTENDED; PENDING / CONFIRMED --cancel--> CANCELLED (a confirmed booking
 * posts EVENT_BOOKING_CANCEL).
 */
public enum BookingStatus {
    PENDING, CONFIRMED, CANCELLED, ATTENDED
}

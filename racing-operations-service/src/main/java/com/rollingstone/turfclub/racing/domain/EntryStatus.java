package com.rollingstone.turfclub.racing.domain;

/** racing_operations.race_entry.status: ENTERED -> DECLARED -> STARTED -> FINISHED / DISQUALIFIED; SCRATCHED before the cut-off. */
public enum EntryStatus {
    ENTERED, DECLARED, SCRATCHED, STARTED, FINISHED, DISQUALIFIED;

    /** Still part of the field (counts for saddlecloths, field size, jockey bookings). */
    public static boolean isLive(String status) {
        return !SCRATCHED.name().equals(status);
    }
}

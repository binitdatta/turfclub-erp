package com.rollingstone.turfclub.racing.domain;

/**
 * racing_operations.race.status
 * <pre>
 *   SCHEDULED (taking entries) --declare (field closed, draw, purse committed)--> DECLARED
 *   DECLARED --start--> RUNNING --certify results--> OFFICIAL
 *   SCHEDULED / DECLARED --cancel--> CANCELLED (a declared purse is released)
 * </pre>
 */
public enum RaceStatus {
    SCHEDULED, DECLARED, RUNNING, OFFICIAL, CANCELLED
}

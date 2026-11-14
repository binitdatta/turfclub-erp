package com.rollingstone.turfclub.horse.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * horse_registry.horse.status lifecycle:
 * <pre>
 *   PENDING ---activate---> ACTIVE <---> SUSPENDED
 *      |                      |  ^           |
 *      |                      v  |           v
 *      |                    RETIRED ------> DECEASED (terminal)
 *      +---------------------------------> DECEASED
 * </pre>
 * Becoming ACTIVE requires ownership totalling 100 % on the day; the first activation charges the
 * registration fee (accounting event HORSE_REGISTRATION_FEE).
 */
public enum HorseStatus {
    PENDING, ACTIVE, SUSPENDED, RETIRED, DECEASED;

    public Set<HorseStatus> allowedNext() {
        return switch (this) {
            case PENDING -> EnumSet.of(ACTIVE, DECEASED);
            case ACTIVE -> EnumSet.of(SUSPENDED, RETIRED, DECEASED);
            case SUSPENDED -> EnumSet.of(ACTIVE, RETIRED, DECEASED);
            case RETIRED -> EnumSet.of(ACTIVE, DECEASED);
            case DECEASED -> EnumSet.noneOf(HorseStatus.class);
        };
    }

    public boolean canMoveTo(HorseStatus next) {
        return allowedNext().contains(next);
    }

    /** Button label for a transition into this status. */
    public String actionLabel() {
        return switch (this) {
            case PENDING -> "Pending";
            case ACTIVE -> "Activate";
            case SUSPENDED -> "Suspend";
            case RETIRED -> "Retire";
            case DECEASED -> "Record death";
        };
    }
}

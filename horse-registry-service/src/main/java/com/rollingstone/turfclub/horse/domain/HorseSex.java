package com.rollingstone.turfclub.horse.domain;

/** horse_registry.horse.sex */
public enum HorseSex {
    COLT("Colt (entire male under 5)"),
    FILLY("Filly (female under 5)"),
    HORSE("Horse / stallion (entire male)"),
    MARE("Mare (female 5+)"),
    GELDING("Gelding (castrated male)");

    private final String label;

    HorseSex(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** Can be recorded as a sire. */
    public boolean isMaleEntire() {
        return this == HORSE || this == COLT;
    }

    /** Can be recorded as a dam. */
    public boolean isFemale() {
        return this == MARE || this == FILLY;
    }

    public static HorseSex of(String value) {
        return value == null ? null : HorseSex.valueOf(value);
    }
}

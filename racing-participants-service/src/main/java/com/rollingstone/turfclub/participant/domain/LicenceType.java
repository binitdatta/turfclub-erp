package com.rollingstone.turfclub.participant.domain;

/** racing_participants.participant_license.license_type */
public enum LicenceType {
    JOCKEY("Jockey", "Jockeys", "/jockeys", "bi-person-arms-up", true),
    TRAINER("Trainer", "Trainers", "/trainers", "bi-stopwatch", true),
    OWNER("Owner", "Owners", "/owners", "bi-briefcase", false),
    OFFICIAL("Race official", "Officials", "/officials", "bi-flag", true);

    private final String label;
    private final String plural;
    private final String path;
    private final String icon;
    private final boolean personOnly;

    LicenceType(String label, String plural, String path, String icon, boolean personOnly) {
        this.label = label;
        this.plural = plural;
        this.path = path;
        this.icon = icon;
        this.personOnly = personOnly;
    }

    public String getLabel() { return label; }
    public String getPlural() { return plural; }
    public String getPath() { return path; }
    public String getIcon() { return icon; }

    /** Jockeys, trainers and officials are people; owners may be people or organisations. */
    public boolean isPersonOnly() { return personOnly; }

    /** Fee schedule code (PARTICIPANT module): LICENCE_JOCKEY ... */
    public String feeCode() {
        return "LICENCE_" + name();
    }

    public static LicenceType parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LicenceType.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown licence type " + value);
        }
    }
}

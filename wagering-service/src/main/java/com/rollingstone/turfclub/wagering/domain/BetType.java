package com.rollingstone.turfclub.wagering.domain;

/**
 * wagering.betting_pool.bet_type. selections = runners on a ticket; ordered = the order of the selections
 * matters; places = how many finishing places a single-runner bet is paid on.
 */
public enum BetType {
    WIN(1, false, 1, "Wins the race"),
    PLACE(1, false, 2, "Finishes 1st or 2nd"),
    SHOW(1, false, 3, "Finishes 1st, 2nd or 3rd"),
    EXACTA(2, true, 0, "First two in exact order"),
    QUINELLA(2, false, 0, "First two in either order"),
    TRIFECTA(3, true, 0, "First three in exact order");

    private final int selections;
    private final boolean ordered;
    private final int places;
    private final String description;

    BetType(int selections, boolean ordered, int places, String description) {
        this.selections = selections;
        this.ordered = ordered;
        this.places = places;
        this.description = description;
    }

    public int getSelections() { return selections; }
    public boolean isOrdered() { return ordered; }
    /** WIN / PLACE / SHOW: paid if the runner finishes within this many places. */
    public int getPlaces() { return places; }
    public boolean isSingleRunner() { return selections == 1; }
    /** PLACE and SHOW pay every placed runner: the profit (not the whole net pool) is shared. */
    public boolean isPlacePool() { return selections == 1 && places > 1; }
    public String getDescription() { return description; }

    public static BetType parse(String value) {
        try {
            return BetType.valueOf(value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown bet type " + value + " (WIN, PLACE, SHOW, EXACTA, QUINELLA, TRIFECTA)");
        }
    }
}

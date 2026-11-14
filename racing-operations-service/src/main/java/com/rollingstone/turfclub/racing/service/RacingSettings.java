package com.rollingstone.turfclub.racing.service;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.lookup.VenueRef;

/** turfclub.racing.* settings and the venue clock (race times are venue local time). */
@Component("racing")
public class RacingSettings {

    private final int scratchCutoffMinutes;
    private final int jockeyGapMinutes;
    private final int maxRunners;
    private final int minRunners;

    public RacingSettings(@Value("${turfclub.racing.scratch-cutoff-minutes:60}") int scratchCutoffMinutes,
                          @Value("${turfclub.racing.jockey-gap-minutes:20}") int jockeyGapMinutes,
                          @Value("${turfclub.racing.max-runners:14}") int maxRunners,
                          @Value("${turfclub.racing.min-runners:2}") int minRunners) {
        this.scratchCutoffMinutes = scratchCutoffMinutes;
        this.jockeyGapMinutes = jockeyGapMinutes;
        this.maxRunners = maxRunners;
        this.minRunners = minRunners;
    }

    /** Current wall-clock time at the venue. */
    public LocalDateTime venueNow(VenueRef venue) {
        String zone = venue == null || venue.getTimezoneName() == null ? "UTC" : venue.getTimezoneName();
        try {
            return LocalDateTime.now(ZoneId.of(zone));
        } catch (RuntimeException ex) {
            return LocalDateTime.now(ZoneId.of("UTC"));
        }
    }

    public int getScratchCutoffMinutes() { return scratchCutoffMinutes; }
    public int getJockeyGapMinutes() { return jockeyGapMinutes; }
    public int getMaxRunners() { return maxRunners; }
    public int getMinRunners() { return minRunners; }
}

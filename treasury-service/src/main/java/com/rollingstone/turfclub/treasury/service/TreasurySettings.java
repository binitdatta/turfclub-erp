package com.rollingstone.turfclub.treasury.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/** Treasury settings (bean {@code treasury}): MATCH_WINDOW_DAYS (fee schedule, module TREASURY, default 5). */
@Component("treasury")
public class TreasurySettings {

    private final FeeService fees;
    private final LookupService lookups;
    private final int maxStatementLines;

    public TreasurySettings(FeeService fees, LookupService lookups,
                            @Value("${turfclub.treasury.max-statement-lines:5000}") int maxStatementLines) {
        this.fees = fees;
        this.lookups = lookups;
        this.maxStatementLines = maxStatementLines;
    }

    public int matchWindowDays(Long entityId) {
        return fees.activeFee(entityId, "MATCH_WINDOW_DAYS").map(FeeSchedule::getAmount).map(BigDecimal::intValue).orElse(5);
    }

    public int maxStatementLines() {
        return maxStatementLines;
    }

    public Long defaultEntityId() {
        return lookups.defaultEntity().getId();
    }

    public LocalDate today() {
        List<VenueRef> venues = lookups.venues();
        return venues.isEmpty() ? LocalDate.now() : venues.get(0).localNow().toLocalDate();
    }
}

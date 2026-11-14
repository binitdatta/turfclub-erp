package com.rollingstone.turfclub.hospitality.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/**
 * Hospitality settings from the fee schedule (Admin > Fees, module HOSPITALITY): TAX_RATE_&lt;TAX_CODE&gt; (percent),
 * RESERVATION_MINUTES, EVENT_&lt;event code&gt; (price per attendee).
 */
@Component("hospitality")
public class HospitalitySettings {

    private final FeeService fees;
    private final LookupService lookups;

    public HospitalitySettings(FeeService fees, LookupService lookups) {
        this.fees = fees;
        this.lookups = lookups;
    }

    /** Sales tax percent of a tax code; a code without TAX_RATE_ setting is taxed at 0. */
    public BigDecimal taxRate(Long entityId, String taxCode) {
        if (taxCode == null || taxCode.isBlank()) {
            return BigDecimal.ZERO;
        }
        return fees.activeFee(entityId, "TAX_RATE_" + taxCode.trim().toUpperCase(Locale.ROOT)).map(FeeSchedule::getAmount)
                .orElse(BigDecimal.ZERO);
    }

    public int reservationMinutes(Long entityId) {
        return fees.activeFee(entityId, "RESERVATION_MINUTES").map(FeeSchedule::getAmount).map(BigDecimal::intValue).orElse(120);
    }

    public Optional<FeeSchedule> eventPrice(Long entityId, String feeCode) {
        return fees.activeFee(entityId, feeCode);
    }

    /** Now at the club (time zone of the first venue). */
    public LocalDateTime clubNow() {
        List<VenueRef> venues = lookups.venues();
        return venues.isEmpty() ? LocalDateTime.now() : venues.get(0).localNow();
    }
}

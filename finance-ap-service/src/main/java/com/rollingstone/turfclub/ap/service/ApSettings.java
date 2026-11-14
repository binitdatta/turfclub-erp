package com.rollingstone.turfclub.ap.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/**
 * Accounts payable settings (bean {@code apSettings}): MATCH_TOLERANCE_PCT from the fee schedule (module AP, default 2),
 * turfclub.ap.separate-approver (default true: the user who entered an invoice cannot approve it).
 */
@Component("apSettings")
public class ApSettings {

    public static final String GRNI_ACCOUNT = "2110";

    private final FeeService fees;
    private final LookupService lookups;
    private final boolean separateApprover;

    public ApSettings(FeeService fees, LookupService lookups, @Value("${turfclub.ap.separate-approver:true}") boolean separateApprover) {
        this.fees = fees;
        this.lookups = lookups;
        this.separateApprover = separateApprover;
    }

    public BigDecimal tolerancePct(Long entityId) {
        return fees.activeFee(entityId, "MATCH_TOLERANCE_PCT").map(FeeSchedule::getAmount).orElse(new BigDecimal("2.00"));
    }

    public boolean isSeparateApprover() {
        return separateApprover;
    }

    public Long defaultEntityId() {
        return lookups.defaultEntity().getId();
    }

    /** Today at the club (time zone of the first venue). */
    public LocalDate today() {
        List<VenueRef> venues = lookups.venues();
        return venues.isEmpty() ? LocalDate.now() : venues.get(0).localNow().toLocalDate();
    }
}

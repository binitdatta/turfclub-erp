package com.rollingstone.turfclub.ar.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/** Accounts receivable settings (bean {@code arSettings}): TERMS_DAYS from the fee schedule (module AR, default 30). */
@Component("arSettings")
public class ArSettings {

    /** receivable of invoices raised in AR (the AR_INVOICE_POSTED rule's debit account) */
    public static final String RECEIVABLE_ACCOUNT = "1210";

    private final FeeService fees;
    private final LookupService lookups;

    public ArSettings(FeeService fees, LookupService lookups) {
        this.fees = fees;
        this.lookups = lookups;
    }

    public int termsDays(Long entityId) {
        return fees.activeFee(entityId, "TERMS_DAYS").map(FeeSchedule::getAmount).map(BigDecimal::intValue).orElse(30);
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

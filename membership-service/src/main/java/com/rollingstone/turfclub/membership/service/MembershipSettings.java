package com.rollingstone.turfclub.membership.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/** Membership settings (Admin > Fees, MEMBERSHIP / RENEWAL_LEAD_DAYS) and the club's calendar day. */
@Component("membershipSettings")
public class MembershipSettings {

    private final FeeService fees;
    private final LookupService lookups;

    public MembershipSettings(FeeService fees, LookupService lookups) {
        this.fees = fees;
        this.lookups = lookups;
    }

    /** Today at the club (time zone of the first venue). */
    public LocalDate today() {
        List<VenueRef> venues = lookups.venues();
        return venues.isEmpty() ? LocalDate.now() : venues.get(0).localNow().toLocalDate();
    }

    public int renewalLeadDays(Long entityId) {
        return fees.activeFee(entityId, "RENEWAL_LEAD_DAYS").map(FeeSchedule::getAmount).map(a -> a.intValue()).orElse(30);
    }
}

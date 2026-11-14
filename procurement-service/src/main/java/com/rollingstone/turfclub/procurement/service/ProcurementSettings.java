package com.rollingstone.turfclub.procurement.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/**
 * Purchasing settings (bean {@code procurement}). turfclub.procurement.separate-approver (default true): the user who
 * raised a purchase order cannot approve it.
 */
@Component("procurement")
public class ProcurementSettings {

    private final LookupService lookups;
    private final boolean separateApprover;

    public ProcurementSettings(LookupService lookups,
                               @Value("${turfclub.procurement.separate-approver:true}") boolean separateApprover) {
        this.lookups = lookups;
        this.separateApprover = separateApprover;
    }

    public boolean isSeparateApprover() {
        return separateApprover;
    }

    public Long defaultEntityId() {
        return lookups.defaultEntity().getId();
    }

    /** Now at the club (time zone of the first venue). */
    public LocalDateTime clubNow() {
        List<VenueRef> venues = lookups.venues();
        return venues.isEmpty() ? LocalDateTime.now() : venues.get(0).localNow();
    }
}

package com.rollingstone.turfclub.inventory.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;

/**
 * {@code @inventory.canReceive(authentication)} guards POST /api/v1/receipts and /api/v1/supplier-returns: inventory
 * managers, or procurement-service's service account (turfclub.inventory.receipt-client).
 */
@Component("inventory")
public class InventorySettings {

    private final String receiptClient;
    private final LookupService lookups;

    public InventorySettings(@Value("${turfclub.inventory.receipt-client:service-account-svc-procurement}") String receiptClient,
                             LookupService lookups) {
        this.receiptClient = receiptClient;
        this.lookups = lookups;
    }

    public boolean canReceive(Authentication authentication) {
        return authentication != null && (receiptClient.equals(authentication.getName())
                || authentication.getAuthorities().stream().anyMatch(a -> "ROLE_INVENTORY_MANAGE".equals(a.getAuthority())));
    }

    /** Now at the club (time zone of the first venue). */
    public LocalDateTime clubNow() {
        List<VenueRef> venues = lookups.venues();
        return venues.isEmpty() ? LocalDateTime.now() : venues.get(0).localNow();
    }
}

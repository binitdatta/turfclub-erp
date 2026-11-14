package com.rollingstone.turfclub.gl.web;

import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.lookup.LookupService;

/** Default legal entity / currency when a screen is opened without filters. */
@Component
public class GlDefaults {

    private final LookupService lookups;

    public GlDefaults(LookupService lookups) {
        this.lookups = lookups;
    }

    public Long entityId(Long requested) {
        if (requested != null) {
            return requested;
        }
        List<LegalEntityRef> entities = lookups.legalEntities();
        return entities.isEmpty() ? null : entities.get(0).getId();
    }

    public String currency(Long entityId, String requested) {
        if (requested != null && !requested.isBlank()) {
            return requested;
        }
        for (LegalEntityRef entity : lookups.legalEntities()) {
            if (entity.getId().equals(entityId)) {
                return entity.getBaseCurrency();
            }
        }
        return "USD";
    }
}

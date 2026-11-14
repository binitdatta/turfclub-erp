package com.rollingstone.turfclub.hospitality.integration;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.integration.ServiceApiClient;

/**
 * membership-service REST API (client credentials, svc-hospitality). A member may book or charge only when
 * membership-service says the membership is in good standing today; the rule lives there.
 */
@Component
public class MembershipClient {

    public record Standing(Long memberId, String memberNumber, Long memberPartyId, String name, String plan, int maxGuests,
                           LocalDate expiresOn, String status, boolean inGoodStanding, Long dependentPartyId,
                           String dependentName, List<String> reasons) {
    }

    private final ServiceApiClient api;

    public MembershipClient(ServiceApiClient api) {
        this.api = api;
    }

    public Standing standing(Long memberId) {
        return api.get("MEMBERSHIP", "/api/v1/members/standing?memberId=" + memberId, Standing.class);
    }

    /** Fails with "is in no good standing" unless the member may use the club today. */
    public Standing requireGoodStanding(Long memberId) {
        Standing s = standing(memberId);
        if (s == null || !s.inGoodStanding()) {
            throw new IllegalStateException(s == null ? "Membership " + memberId + " not found."
                    : String.join("; ", s.reasons()) + " - not in good standing.");
        }
        return s;
    }
}

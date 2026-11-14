package com.rollingstone.turfclub.racing.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.integration.ServiceApiClient;

/**
 * Race-entry checks delegated to the owning services over their REST APIs (client credentials, SVC_READ):
 * <ul>
 *   <li>horse-registry-service - eligibility on race day, owners in force</li>
 *   <li>racing-participants-service - licence checks, the horse's trainer on race day</li>
 * </ul>
 * The rules stay in the service that owns the data; race operations never reads horse_registry or
 * racing_participants tables to decide eligibility.
 */
@Component
public class RegistryClient {

    public record Eligibility(boolean eligible, LocalDate date, String status, BigDecimal ownershipTotal,
                              LocalDateTime withdrawnUntil, List<String> reasons) {
    }

    public record OwnerShare(Long partyId, String owner, BigDecimal ownershipPct, LocalDate effectiveFrom, LocalDate effectiveTo) {
    }

    public record LicenceInfo(Long id, String licenseNo, String issuingAuthority, LocalDate validFrom, LocalDate validTo, String status) {
    }

    public record LicenceCheck(Long partyId, String licenseType, LocalDate date, boolean valid, LicenceInfo licence) {
    }

    public record TrainerInfo(Long horseId, String horse, LocalDate date, Long trainerPartyId, String trainer,
                              LocalDate startDate, LocalDate endDate) {
    }

    private final ServiceApiClient api;

    public RegistryClient(ServiceApiClient api) {
        this.api = api;
    }

    public Eligibility horseEligibility(Long horseId, LocalDate day) {
        return api.get("HORSE", "/api/v1/horses/" + horseId + "/eligibility?date=" + day, Eligibility.class);
    }

    /** Owners in force on the day, largest share first. */
    public List<OwnerShare> owners(Long horseId, LocalDate day) {
        OwnerShare[] owners = api.get("HORSE", "/api/v1/horses/" + horseId + "/ownership?date=" + day, OwnerShare[].class);
        return owners == null ? List.of() : Arrays.asList(owners);
    }

    public LicenceCheck licence(Long partyId, String type, LocalDate day) {
        return api.get("PARTICIPANT", "/api/v1/licences/check?partyId=" + partyId + "&type=" + type + "&date=" + day,
                LicenceCheck.class);
    }

    public boolean hasValidLicence(Long partyId, String type, LocalDate day) {
        LicenceCheck check = licence(partyId, type, day);
        return check != null && check.valid();
    }

    public TrainerInfo trainer(Long horseId, LocalDate day) {
        return api.get("PARTICIPANT", "/api/v1/horses/" + horseId + "/trainer?date=" + day, TrainerInfo.class);
    }
}

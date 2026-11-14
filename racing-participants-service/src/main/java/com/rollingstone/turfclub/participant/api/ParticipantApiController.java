package com.rollingstone.turfclub.participant.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.participant.domain.HorseTrainerAssignment;
import com.rollingstone.turfclub.participant.domain.JockeyContract;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.domain.ParticipantLicense;
import com.rollingstone.turfclub.participant.service.JockeyContractService;
import com.rollingstone.turfclub.participant.service.LicenceService;
import com.rollingstone.turfclub.participant.service.LicenceService.LicenceFilter;
import com.rollingstone.turfclub.participant.service.TrainerAssignmentService;

/**
 * Racing participants REST API (bearer tokens; GET needs SVC_READ or PARTICIPANT_VIEW).
 * <ul>
 *   <li>GET /api/v1/licences?partyId=&amp;type=&amp;status=</li>
 *   <li>GET /api/v1/licences/check?partyId=&amp;type=JOCKEY&amp;date= - used by race entry (Stage 4)</li>
 *   <li>GET /api/v1/horses/{horseId}/trainer?date=</li>
 *   <li>GET /api/v1/participants/{partyId} - licences, contracts, horses in training</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class ParticipantApiController {

    public record LicenceDto(Long id, Long partyId, String holder, String licenseType, String licenseNo,
                             String issuingAuthority, LocalDate validFrom, LocalDate validTo, String status) {
        static LicenceDto of(ParticipantLicense l) {
            return new LicenceDto(l.getId(), l.getParty().getId(), l.getParty().getLabel(), l.getLicenseType(),
                    l.getLicenseNo(), l.getIssuingAuthority(), l.getValidFrom(), l.getValidTo(), l.getStatus());
        }
    }

    public record LicenceCheckDto(Long partyId, String licenseType, LocalDate date, boolean valid, LicenceDto licence) {
    }

    public record TrainerDto(Long horseId, String horse, LocalDate date, Long trainerPartyId, String trainer,
                             LocalDate startDate, LocalDate endDate) {
    }

    public record ContractDto(Long id, String reference, Long jockeyPartyId, String jockey, String entity,
                              LocalDate startDate, LocalDate endDate, BigDecimal baseFee, String currency) {
        static ContractDto of(JockeyContract c) {
            return new ContractDto(c.getId(), c.getReference(), c.getJockey().getId(), c.getJockey().getLabel(),
                    c.getEntity().getCode(), c.getStartDate(), c.getEndDate(), c.getBaseFee(), c.getCurrency());
        }
    }

    public record HorseInTrainingDto(Long horseId, String horse, String horseStatus, LocalDate since) {
        static HorseInTrainingDto of(HorseTrainerAssignment a) {
            return new HorseInTrainingDto(a.getHorse().getId(), a.getHorse().getLabel(), a.getHorse().getStatus(), a.getStartDate());
        }
    }

    public record ParticipantDto(Long partyId, String name, String partyType, String externalRef, String status,
                                 List<LicenceDto> licences, List<ContractDto> contracts, List<HorseInTrainingDto> horsesInTraining) {
    }

    private final LicenceService licenceService;
    private final TrainerAssignmentService assignmentService;
    private final JockeyContractService contractService;
    private final LookupService lookups;

    public ParticipantApiController(LicenceService licenceService, TrainerAssignmentService assignmentService,
                                    JockeyContractService contractService, LookupService lookups) {
        this.licenceService = licenceService;
        this.assignmentService = assignmentService;
        this.contractService = contractService;
        this.lookups = lookups;
    }

    @GetMapping("/licences")
    public List<LicenceDto> licences(@RequestParam(name = "partyId", required = false) Long partyId,
                                     @RequestParam(name = "type", required = false) String type,
                                     @RequestParam(name = "status", required = false) String status,
                                     @RequestParam(name = "size", defaultValue = "200") int size) {
        LicenceType licenceType = LicenceType.parse(type);
        if (partyId != null) {
            return licenceService.ofParty(partyId).stream()
                    .filter(l -> licenceType == null || licenceType.name().equals(l.getLicenseType()))
                    .filter(l -> status == null || status.equalsIgnoreCase(l.getStatus()))
                    .map(LicenceDto::of).toList();
        }
        return licenceService.search(new LicenceFilter(null, licenceType == null ? null : licenceType.name(), status, null, null),
                        PageRequest.of(0, Math.max(1, Math.min(size, 1000)), Sort.by("party.displayName")))
                .getContent().stream().map(LicenceDto::of).toList();
    }

    @GetMapping("/licences/check")
    public LicenceCheckDto check(@RequestParam("partyId") Long partyId, @RequestParam("type") String type,
                                 @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LicenceType licenceType = LicenceType.parse(type);
        if (licenceType == null) {
            throw new IllegalArgumentException("type is required");
        }
        LocalDate day = date == null ? LicenceService.todayUtc() : date;
        Optional<ParticipantLicense> licence = licenceService.validLicence(partyId, licenceType, day);
        return new LicenceCheckDto(partyId, licenceType.name(), day, licence.isPresent(), licence.map(LicenceDto::of).orElse(null));
    }

    @GetMapping("/horses/{horseId}/trainer")
    public TrainerDto trainer(@PathVariable("horseId") Long horseId,
                              @RequestParam(name = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate day = date == null ? LicenceService.todayUtc() : date;
        if (lookups.horse(horseId) == null) {
            throw new NotFoundException("Horse " + horseId);
        }
        return assignmentService.current(horseId, day)
                .map(a -> new TrainerDto(horseId, a.getHorse().getLabel(), day, a.getTrainer().getId(), a.getTrainer().getLabel(),
                        a.getStartDate(), a.getEndDate()))
                .orElse(new TrainerDto(horseId, lookups.horseLabel(horseId), day, null, null, null, null));
    }

    @GetMapping("/participants/{partyId}")
    public ParticipantDto participant(@PathVariable("partyId") Long partyId) {
        PartyRef party = lookups.party(partyId);
        if (party == null) {
            throw new NotFoundException("Party " + partyId);
        }
        return new ParticipantDto(party.getId(), party.getDisplayName(), party.getPartyType(), party.getExternalRef(), party.getStatus(),
                licenceService.ofParty(partyId).stream().map(LicenceDto::of).toList(),
                contractService.ofJockey(partyId).stream().map(ContractDto::of).toList(),
                assignmentService.horsesOf(partyId).stream().map(HorseInTrainingDto::of).toList());
    }
}

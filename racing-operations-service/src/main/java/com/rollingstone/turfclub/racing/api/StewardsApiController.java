package com.rollingstone.turfclub.racing.api;

import java.math.BigDecimal;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.service.EntryChecks;
import com.rollingstone.turfclub.racing.service.EntryService;
import com.rollingstone.turfclub.racing.service.RaceService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Pre-race compliance for the stewards (used by Nova, the AI Raceday Steward's Aide).
 * <ul>
 *   <li>GET /api/v1/races/{id}/runner-checks - every live runner with the race-day problems the ERP would block a
 *       declaration for: horse eligibility (passport, vet withdrawal, status), jockey / trainer licence, double bookings.
 *       SVC_READ or RACING_VIEW.</li>
 *   <li>POST /api/v1/races/{raceId}/entries/{entryId}/scratch - scratches an ENTERED / DECLARED runner before the
 *       scratch deadline. Needs SVC_ENTRY_SCRATCH (the AI's service account, only after a steward approved it in the
 *       workforce inbox) or RACING_MANAGE. Audited with the caller as updated_by.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class StewardsApiController {

    private static final Logger log = LoggerFactory.getLogger(StewardsApiController.class);

    public record RunnerCheckDto(Long entryId, Integer saddlecloth, Long horseId, String horse, Long jockeyPartyId, String jockey,
                                 Long trainerPartyId, String trainer, BigDecimal carriedWeightKg, String status, Long versionNo,
                                 boolean ok, List<String> problems) {
    }

    public record RunnerChecksDto(Long raceId, String race, Long meetingId, String meetingCode, java.time.LocalDate meetingDate,
                                  java.time.LocalDateTime scheduledStart, String raceStatus, java.time.LocalDateTime scratchDeadline,
                                  List<RunnerCheckDto> runners) {
    }

    /** Body of the scratch request: why (kept in the service log and in the workforce audit) and the version seen. */
    public record ScratchRequest(@NotBlank(message = "reason is required") @Size(max = 500) String reason, Long versionNo) {
    }

    private final RaceService raceService;
    private final EntryService entryService;
    private final EntryChecks checks;

    public StewardsApiController(RaceService raceService, EntryService entryService, EntryChecks checks) {
        this.raceService = raceService;
        this.entryService = entryService;
        this.checks = checks;
    }

    @GetMapping("/races/{id}/runner-checks")
    @Transactional(readOnly = true)
    public RunnerChecksDto runnerChecks(@PathVariable("id") Long id) {
        Race race = raceService.get(id);
        List<RunnerCheckDto> runners = raceService.runners(id).stream()
                .filter(RaceEntry::isLive)
                .map(e -> {
                    List<String> problems = checks.runnerProblems(e, race, false);
                    return new RunnerCheckDto(e.getId(), e.getSaddleclothNo() == null ? null : e.getSaddleclothNo().intValue(),
                            e.getHorse().getId(), e.getHorse().getRegisteredName(),
                            e.getJockey() == null ? null : e.getJockey().getId(),
                            e.getJockey() == null ? null : e.getJockey().getDisplayName(),
                            e.getTrainer() == null ? null : e.getTrainer().getId(),
                            e.getTrainer() == null ? null : e.getTrainer().getDisplayName(),
                            e.getCarriedWeightKg(), e.getStatus(), e.getVersionNo(), problems.isEmpty(), problems);
                })
                .toList();
        return new RunnerChecksDto(race.getId(), race.getLabel(), race.getMeeting().getId(), race.getMeeting().getMeetingCode(),
                race.getMeeting().getMeetingDate(), race.getScheduledStart(), race.getStatus(), entryService.scratchDeadline(race),
                runners);
    }

    @PostMapping("/races/{raceId}/entries/{entryId}/scratch")
    @PreAuthorize("hasAnyRole('SVC_ENTRY_SCRATCH', 'RACING_MANAGE')")
    @Transactional
    public RunnerCheckDto scratch(@PathVariable("raceId") Long raceId, @PathVariable("entryId") Long entryId,
                                  @Valid @RequestBody ScratchRequest request) {
        log.info("Scratch race {} entry {} by {}: {}", raceId, entryId, ActorContext.currentActor(), request.reason());
        RaceEntry e = entryService.scratch(raceId, entryId, request.versionNo());
        return new RunnerCheckDto(e.getId(), e.getSaddleclothNo() == null ? null : e.getSaddleclothNo().intValue(),
                e.getHorse().getId(), e.getHorse().getRegisteredName(),
                e.getJockey() == null ? null : e.getJockey().getId(), e.getJockey() == null ? null : e.getJockey().getDisplayName(),
                e.getTrainer() == null ? null : e.getTrainer().getId(), e.getTrainer() == null ? null : e.getTrainer().getDisplayName(),
                e.getCarriedWeightKg(), e.getStatus(), e.getVersionNo(), true, List.of());
    }
}

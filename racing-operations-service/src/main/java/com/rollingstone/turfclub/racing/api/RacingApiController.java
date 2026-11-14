package com.rollingstone.turfclub.racing.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.domain.RaceMeeting;
import com.rollingstone.turfclub.racing.domain.RaceOfficial;
import com.rollingstone.turfclub.racing.domain.RaceResult;
import com.rollingstone.turfclub.racing.service.EntryService;
import com.rollingstone.turfclub.racing.service.MeetingService;
import com.rollingstone.turfclub.racing.service.RaceCardService;
import com.rollingstone.turfclub.racing.service.RaceCardService.CardRace;
import com.rollingstone.turfclub.racing.service.RaceService;
import com.rollingstone.turfclub.racing.service.ResultService;

/**
 * Race operations REST API (bearer tokens; GET needs SVC_READ or RACING_VIEW).
 * <ul>
 *   <li>GET /api/v1/meetings?from=&amp;to=</li>
 *   <li>GET /api/v1/meetings/{id}/race-card - races, runners, officials</li>
 *   <li>GET /api/v1/races/{id} - one race with runners and results</li>
 *   <li>GET /api/v1/races/{id}/entry-check?horseId=&amp;jockeyId=&amp;trainerId= - the entry rules, nothing saved</li>
 *   <li>GET /api/v1/races/{id}/results - finishing order; "official" tells wagering / prizes (Stage 5) they may settle</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class RacingApiController {

    public record MeetingDto(Long id, String meetingCode, LocalDate meetingDate, String venueCode, String venue, String status) {
        static MeetingDto of(RaceMeeting m) {
            return new MeetingDto(m.getId(), m.getMeetingCode(), m.getMeetingDate(), m.getVenue().getCode(),
                    m.getVenue().getName(), m.getStatus());
        }
    }

    public record RunnerDto(Long entryId, Integer saddlecloth, Integer draw, Long horseId, String horse, String registrationNo,
                            Long jockeyPartyId, String jockey, Long trainerPartyId, String trainer, BigDecimal carriedWeightKg,
                            String status) {
        static RunnerDto of(RaceEntry e) {
            return new RunnerDto(e.getId(), e.getSaddleclothNo() == null ? null : e.getSaddleclothNo().intValue(),
                    e.getDrawNo() == null ? null : e.getDrawNo().intValue(), e.getHorse().getId(), e.getHorse().getRegisteredName(),
                    e.getHorse().getRegistrationNo(), e.getJockey() == null ? null : e.getJockey().getId(),
                    e.getJockey() == null ? null : e.getJockey().getDisplayName(),
                    e.getTrainer() == null ? null : e.getTrainer().getId(),
                    e.getTrainer() == null ? null : e.getTrainer().getDisplayName(), e.getCarriedWeightKg(), e.getStatus());
        }
    }

    public record OfficialDto(Long partyId, String name, String role) {
        static OfficialDto of(RaceOfficial o) {
            return new OfficialDto(o.getOfficial().getId(), o.getOfficial().getDisplayName(), o.getRoleCode());
        }
    }

    public record ResultDto(Long entryId, Integer position, Long horseId, String horse, Integer saddlecloth, String finishTime,
                            Integer finishTimeMs, boolean disqualified, LocalDateTime officialAt) {
        static ResultDto of(RaceResult r) {
            RaceEntry e = r.getEntry();
            return new ResultDto(e.getId(), r.getFinishPosition() == null ? null : r.getFinishPosition().intValue(),
                    e.getHorse().getId(), e.getHorse().getRegisteredName(),
                    e.getSaddleclothNo() == null ? null : e.getSaddleclothNo().intValue(), r.getFinishTimeText(),
                    r.getFinishTimeMs(), Boolean.TRUE.equals(r.getDisqualified()), r.getOfficialAt());
        }
    }

    public record RaceDto(Long id, Long meetingId, String meetingCode, LocalDate meetingDate, Integer raceNo, String raceName,
                          LocalDateTime scheduledStart, Integer distanceM, String surface, BigDecimal purseAmount, String status,
                          List<RunnerDto> runners, List<OfficialDto> officials, List<ResultDto> results) {
    }

    public record RaceCardDto(MeetingDto meeting, List<RaceDto> races) {
    }

    public record EntryCheckDto(Long raceId, Long horseId, boolean eligible, Long trainerPartyId, String trainer,
                                Long jockeyPartyId, String jockey, List<String> problems) {
    }

    public record RaceResultsDto(Long raceId, String race, String status, boolean official, List<ResultDto> results) {
    }

    private final MeetingService meetingService;
    private final RaceService raceService;
    private final RaceCardService cardService;
    private final ResultService resultService;
    private final EntryService entryService;

    public RacingApiController(MeetingService meetingService, RaceService raceService, RaceCardService cardService,
                               ResultService resultService, EntryService entryService) {
        this.entryService = entryService;
        this.meetingService = meetingService;
        this.raceService = raceService;
        this.cardService = cardService;
        this.resultService = resultService;
    }

    @GetMapping("/meetings")
    public List<MeetingDto> meetings(@RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().minusDays(7) : from;
        LocalDate end = to == null ? start.plusDays(60) : to;
        return meetingService.between(start, end).stream().map(MeetingDto::of).toList();
    }

    @GetMapping("/meetings/{id}/race-card")
    public RaceCardDto raceCard(@PathVariable("id") Long id) {
        RaceMeeting meeting = meetingService.get(id);
        List<RaceDto> races = cardService.card(meeting).stream().map(c -> raceDto(c.race(), meeting, c)).toList();
        return new RaceCardDto(MeetingDto.of(meeting), races);
    }

    @GetMapping("/races/{id}")
    public RaceDto race(@PathVariable("id") Long id) {
        Race race = raceService.get(id);
        CardRace card = new CardRace(race, raceService.runners(id), raceService.officials(id), resultService.ofRace(id));
        return raceDto(race, race.getMeeting(), card);
    }

    @GetMapping("/races/{id}/results")
    public RaceResultsDto results(@PathVariable("id") Long id) {
        Race race = raceService.get(id);
        List<ResultDto> results = resultService.ofRace(id).stream().map(ResultDto::of).toList();
        return new RaceResultsDto(race.getId(), race.getLabel(), race.getStatus(), "OFFICIAL".equals(race.getStatus()), results);
    }

    /** Would the horse (with this jockey / trainer) be accepted? Runs the live cross-service checks, saves nothing. */
    @GetMapping("/races/{id}/entry-check")
    public EntryCheckDto entryCheck(@PathVariable("id") Long id, @RequestParam("horseId") Long horseId,
                                    @RequestParam(name = "jockeyId", required = false) Long jockeyId,
                                    @RequestParam(name = "trainerId", required = false) Long trainerId) {
        EntryService.PreCheck check = entryService.preCheck(id, horseId, jockeyId, trainerId);
        return new EntryCheckDto(id, horseId, check.ok(),
                check.trainer() == null ? null : check.trainer().getId(), check.trainer() == null ? null : check.trainer().getDisplayName(),
                check.jockey() == null ? null : check.jockey().getId(), check.jockey() == null ? null : check.jockey().getDisplayName(),
                check.problems());
    }

    private static RaceDto raceDto(Race race, RaceMeeting meeting, CardRace card) {
        return new RaceDto(race.getId(), meeting.getId(), meeting.getMeetingCode(), meeting.getMeetingDate(),
                race.getRaceNo().intValue(), race.getRaceName(), race.getScheduledStart(), race.getDistanceM(),
                race.getSurface(), race.getPurseAmount(), race.getStatus(),
                card.runners().stream().map(RunnerDto::of).toList(),
                card.officials().stream().map(OfficialDto::of).toList(),
                card.results().stream().map(ResultDto::of).toList());
    }
}

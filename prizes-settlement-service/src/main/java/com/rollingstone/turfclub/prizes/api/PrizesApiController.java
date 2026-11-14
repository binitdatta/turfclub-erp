package com.rollingstone.turfclub.prizes.api;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.prizes.domain.PrizeAward;
import com.rollingstone.turfclub.prizes.domain.PrizeSchedule;
import com.rollingstone.turfclub.prizes.domain.TicketPayout;
import com.rollingstone.turfclub.prizes.service.AwardService;
import com.rollingstone.turfclub.prizes.service.PayoutService;
import com.rollingstone.turfclub.prizes.service.ScheduleService;
import com.rollingstone.turfclub.common.web.NotFoundException;

/**
 * Prizes &amp; settlement REST API (bearer tokens; GET needs SVC_READ or PRIZE_VIEW).
 * <ul>
 *   <li>GET /api/v1/races/{raceId}/prize-schedule</li>
 *   <li>GET /api/v1/races/{raceId}/awards</li>
 *   <li>GET /api/v1/parties/{partyId}/awards - prize money of an owner, jockey or trainer</li>
 *   <li>GET /api/v1/tickets/{ticketId}/payout</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class PrizesApiController {

    public record ScheduleLineDto(int position, BigDecimal amount, String currency) {
    }

    public record AwardDto(Long id, Long raceId, String race, Integer position, Long horseId, String horse, String awardType,
                           Long beneficiaryPartyId, String beneficiary, BigDecimal gross, BigDecimal withholding,
                           BigDecimal net, String currency, String status) {
        static AwardDto of(PrizeAward a) {
            var entry = a.getResult().getEntry();
            return new AwardDto(a.getId(), entry.getRace().getId(), entry.getRace().getFullLabel(),
                    a.getResult().getFinishPosition() == null ? null : a.getResult().getFinishPosition().intValue(),
                    entry.getHorse().getId(), entry.getHorse().getRegisteredName(), a.getAwardType(),
                    a.getBeneficiary().getId(), a.getBeneficiary().getDisplayName(), a.getGrossAmount(),
                    a.getWithholdingAmount(), a.getNetAmount(), a.getCurrency(), a.getStatus());
        }
    }

    public record PayoutDto(Long id, Long ticketId, String ticketNumber, BigDecimal gross, BigDecimal taxWithheld,
                            BigDecimal paid, String status, String paymentReference, LocalDateTime paidAt,
                            Long beneficiaryPartyId) {
        static PayoutDto of(TicketPayout p) {
            return new PayoutDto(p.getId(), p.getTicket().getId(), p.getTicket().getTicketNumber(), p.getGrossAmount(),
                    p.getTaxWithheld(), p.getPaidAmount(), p.getStatus(), p.getPaymentReference(), p.getPaidAt(),
                    p.getBeneficiary() == null ? null : p.getBeneficiary().getId());
        }
    }

    private final ScheduleService scheduleService;
    private final AwardService awardService;
    private final PayoutService payoutService;

    public PrizesApiController(ScheduleService scheduleService, AwardService awardService, PayoutService payoutService) {
        this.scheduleService = scheduleService;
        this.awardService = awardService;
        this.payoutService = payoutService;
    }

    @GetMapping("/races/{raceId}/prize-schedule")
    public List<ScheduleLineDto> schedule(@PathVariable("raceId") Long raceId) {
        scheduleService.race(raceId);
        List<PrizeSchedule> lines = scheduleService.ofRace(raceId);
        return lines.stream().map(s -> new ScheduleLineDto(s.getFinishPosition().intValue(), s.getPrizeAmount(), s.getCurrency())).toList();
    }

    @GetMapping("/races/{raceId}/awards")
    public List<AwardDto> awards(@PathVariable("raceId") Long raceId) {
        scheduleService.race(raceId);
        return awardService.ofRace(raceId).stream().map(AwardDto::of).toList();
    }

    @GetMapping("/parties/{partyId}/awards")
    public List<AwardDto> partyAwards(@PathVariable("partyId") Long partyId) {
        return awardService.ofParty(partyId).stream().map(AwardDto::of).toList();
    }

    @GetMapping("/tickets/{ticketId}/payout")
    public PayoutDto payout(@PathVariable("ticketId") Long ticketId) {
        TicketPayout payout = payoutService.ofTicket(ticketId);
        if (payout == null) {
            throw new NotFoundException("Payout for ticket " + ticketId);
        }
        return PayoutDto.of(payout);
    }
}

package com.rollingstone.turfclub.prizes.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.integration.ServiceApiClient;

/**
 * The services prize settlement depends on (client credentials, svc-prizes):
 * <ul>
 *   <li>racing-operations-service - the certified race (runners with jockey / trainer, official results)</li>
 *   <li>horse-registry-service - owners in force on race day (prize money split by ownership share)</li>
 *   <li>wagering-service - winning tickets with payouts; reports a ticket as paid</li>
 * </ul>
 */
@Component
public class SettlementClients {

    public record Runner(Long entryId, Integer saddlecloth, Integer draw, Long horseId, String horse, String registrationNo,
                         Long jockeyPartyId, String jockey, Long trainerPartyId, String trainer, BigDecimal carriedWeightKg,
                         String status) {
    }

    public record Result(Long entryId, Integer position, Long horseId, String horse, Integer saddlecloth, String finishTime,
                         Integer finishTimeMs, boolean disqualified, LocalDateTime officialAt) {
    }

    public record Race(Long id, Long meetingId, String meetingCode, LocalDate meetingDate, Integer raceNo, String raceName,
                       LocalDateTime scheduledStart, Integer distanceM, String surface, BigDecimal purseAmount, String status,
                       List<Runner> runners, List<Result> results) {

        public boolean isOfficial() {
            return "OFFICIAL".equals(status);
        }

        public String label() {
            return meetingCode + " R" + raceNo + " " + raceName;
        }
    }

    public record OwnerShare(Long partyId, String owner, BigDecimal ownershipPct, LocalDate effectiveFrom, LocalDate effectiveTo) {
    }

    public record WinningTicket(Long ticketId, String ticketNumber, Long poolId, Long raceId, String race, String betType,
                                String combination, BigDecimal stake, BigDecimal dividend, BigDecimal payout, String currency,
                                String status, Long purchaserPartyId) {
    }

    public record TicketInfo(Long id, String ticketNumber, String status) {
    }

    private final ServiceApiClient api;

    public SettlementClients(ServiceApiClient api) {
        this.api = api;
    }

    public Race race(Long raceId) {
        return api.get("RACING", "/api/v1/races/" + raceId, Race.class);
    }

    /** Owners in force on the day, largest share first. */
    public List<OwnerShare> owners(Long horseId, LocalDate day) {
        OwnerShare[] owners = api.get("HORSE", "/api/v1/horses/" + horseId + "/ownership?date=" + day, OwnerShare[].class);
        return owners == null ? List.of() : Arrays.asList(owners);
    }

    public List<WinningTicket> winningTickets(Long raceId) {
        WinningTicket[] tickets = api.get("WAGERING", "/api/v1/races/" + raceId + "/winning-tickets", WinningTicket[].class);
        return tickets == null ? List.of() : Arrays.asList(tickets);
    }

    /** Tells wagering-service the ticket was paid (WON -> PAID; repeating it is harmless). */
    public TicketInfo markTicketPaid(Long ticketId, String paymentReference) {
        return api.post("WAGERING", "/api/v1/tickets/" + ticketId + "/paid", Map.of("paymentReference", paymentReference),
                TicketInfo.class);
    }
}

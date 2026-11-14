package com.rollingstone.turfclub.wagering.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.integration.ServiceApiClient;

/**
 * Race operations REST API (client credentials, SVC_READ). Settlement only trusts what racing-operations-service
 * certifies: GET /api/v1/races/{id} returns the runners (scratchings) and the official results.
 */
@Component
public class RacingClient {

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

    private final ServiceApiClient api;

    public RacingClient(ServiceApiClient api) {
        this.api = api;
    }

    public Race race(Long raceId) {
        return api.get("RACING", "/api/v1/races/" + raceId, Race.class);
    }
}

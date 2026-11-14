package com.rollingstone.turfclub.wagering.form;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Window / kiosk sale. first, second, third = runners in the order picked (only as many as the bet type needs). */
public class TicketForm {

    @NotNull(message = "Select the race")
    private Long raceId;

    @NotBlank(message = "Select the bet type")
    private String betType;

    private Long first;
    private Long second;
    private Long third;

    @NotNull(message = "Enter the stake")
    @DecimalMin(value = "0.01", message = "The stake must be positive")
    @Digits(integer = 14, fraction = 2, message = "Whole cents only")
    private BigDecimal stake;

    @NotBlank(message = "Select the channel")
    private String channel;

    private Long purchaserPartyId;

    /** Generated when the form is shown; a double submit sells one ticket only. */
    @NotBlank
    private String idempotencyKey;

    public List<Long> entryIds(int count) {
        List<Long> ids = new ArrayList<>();
        Long[] picks = {first, second, third};
        for (int i = 0; i < Math.min(count, picks.length); i++) {
            ids.add(picks[i]);
        }
        return ids;
    }

    public Long getRaceId() { return raceId; }
    public void setRaceId(Long raceId) { this.raceId = raceId; }
    public String getBetType() { return betType; }
    public void setBetType(String betType) { this.betType = betType; }
    public Long getFirst() { return first; }
    public void setFirst(Long first) { this.first = first; }
    public Long getSecond() { return second; }
    public void setSecond(Long second) { this.second = second; }
    public Long getThird() { return third; }
    public void setThird(Long third) { this.third = third; }
    public BigDecimal getStake() { return stake; }
    public void setStake(BigDecimal stake) { this.stake = stake; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public Long getPurchaserPartyId() { return purchaserPartyId; }
    public void setPurchaserPartyId(Long purchaserPartyId) { this.purchaserPartyId = purchaserPartyId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}

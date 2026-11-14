package com.rollingstone.turfclub.prizes.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;

/**
 * Prize settlement configuration from the fee schedule (Admin > Fees, module PRIZE):
 * PRIZE_SPLIT_1..n (percent of the purse per position), JOCKEY_SHARE_PCT, TRAINER_SHARE_PCT,
 * PRIZE_WITHHOLDING_PCT, TICKET_WITHHOLDING_PCT / _THRESHOLD / _ODDS.
 */
@Component("prizes")
public class PrizeSettings {

    private final FeeService fees;

    public PrizeSettings(FeeService fees) {
        this.fees = fees;
    }

    /** Percent of the purse for positions 1, 2, 3 ... (stops at the first missing PRIZE_SPLIT_n). */
    public List<BigDecimal> splits(Long entityId) {
        List<BigDecimal> splits = new ArrayList<>();
        for (int position = 1; position <= 20; position++) {
            Optional<FeeSchedule> fee = fees.activeFee(entityId, "PRIZE_SPLIT_" + position);
            if (fee.isEmpty()) {
                break;
            }
            splits.add(fee.get().getAmount());
        }
        return splits;
    }

    public BigDecimal jockeyPct(Long entityId) {
        return value(entityId, "JOCKEY_SHARE_PCT", "10");
    }

    public BigDecimal trainerPct(Long entityId) {
        return value(entityId, "TRAINER_SHARE_PCT", "10");
    }

    public BigDecimal prizeWithholdingPct(Long entityId) {
        return value(entityId, "PRIZE_WITHHOLDING_PCT", "0");
    }

    public BigDecimal ticketWithholdingPct(Long entityId) {
        return value(entityId, "TICKET_WITHHOLDING_PCT", "24");
    }

    public BigDecimal ticketWithholdingThreshold(Long entityId) {
        return value(entityId, "TICKET_WITHHOLDING_THRESHOLD", "5000");
    }

    public BigDecimal ticketWithholdingOdds(Long entityId) {
        return value(entityId, "TICKET_WITHHOLDING_ODDS", "300");
    }

    private BigDecimal value(Long entityId, String code, String fallback) {
        return fees.activeFee(entityId, code).map(FeeSchedule::getAmount).orElse(new BigDecimal(fallback));
    }
}

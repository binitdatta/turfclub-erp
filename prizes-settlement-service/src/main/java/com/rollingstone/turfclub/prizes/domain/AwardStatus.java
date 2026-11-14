package com.rollingstone.turfclub.prizes.domain;

/**
 * prizes_settlement.prize_award.status: CALCULATED (can be recalculated) --approve race--> APPROVED --pay--> PAID.
 * REVERSED is kept for corrections made directly by finance; PAID and REVERSED are final.
 */
public enum AwardStatus {
    CALCULATED, APPROVED, PAID, REVERSED
}

package com.rollingstone.turfclub.prizes.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Prize-money arithmetic - pure, no I/O. Amounts are in cents precision; remainders go to the first share. */
public final class PrizeCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** A horse with its certified finishing position (disqualified and unplaced runners are left out). */
    public record Placed(Long entryId, int position) {
    }

    private PrizeCalculator() {
    }

    /**
     * Prize money per placed horse. Horses dead-heating for a position share the prize money of the positions
     * they cover equally: two horses tied for 2nd share the 2nd and 3rd prizes.
     */
    public static Map<Long, BigDecimal> horsePrizes(Map<Integer, BigDecimal> schedule, List<Placed> placed) {
        Map<Integer, List<Long>> byPosition = new LinkedHashMap<>();
        List<Placed> sorted = new ArrayList<>(placed);
        sorted.sort(Comparator.comparingInt(Placed::position).thenComparing(Placed::entryId));
        for (Placed p : sorted) {
            byPosition.computeIfAbsent(p.position(), k -> new ArrayList<>()).add(p.entryId());
        }
        Map<Long, BigDecimal> prizes = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Long>> e : byPosition.entrySet()) {
            int position = e.getKey();
            List<Long> tied = e.getValue();
            BigDecimal pot = BigDecimal.ZERO;
            for (int i = 0; i < tied.size(); i++) {
                pot = pot.add(schedule.getOrDefault(position + i, BigDecimal.ZERO));
            }
            if (pot.signum() == 0) {
                continue;
            }
            List<BigDecimal> equal = new ArrayList<>();
            for (int i = 0; i < tied.size(); i++) {
                equal.add(BigDecimal.ONE);
            }
            List<BigDecimal> shares = split(pot, equal);
            for (int i = 0; i < tied.size(); i++) {
                prizes.put(tied.get(i), shares.get(i));
            }
        }
        return prizes;
    }

    /** Splits amount by weights, rounded half-up to the cent; the rounding difference goes to the first share. */
    public static List<BigDecimal> split(BigDecimal amount, List<BigDecimal> weights) {
        BigDecimal total = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> shares = new ArrayList<>();
        if (weights.isEmpty() || total.signum() <= 0) {
            return shares;
        }
        BigDecimal allocated = BigDecimal.ZERO;
        for (BigDecimal w : weights) {
            BigDecimal share = amount.multiply(w).divide(total, 2, RoundingMode.HALF_UP);
            shares.add(share);
            allocated = allocated.add(share);
        }
        BigDecimal difference = amount.setScale(2, RoundingMode.HALF_UP).subtract(allocated);
        shares.set(0, shares.get(0).add(difference));
        return shares;
    }

    /** amount x pct / 100, half-up to the cent. */
    public static BigDecimal percent(BigDecimal amount, BigDecimal pct) {
        return amount.multiply(pct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /**
     * Withholding on tote winnings: (payout - stake) x pct when the winnings exceed the threshold AND the payout is at
     * least odds x stake (US W-2G style rule); otherwise zero.
     */
    public static BigDecimal ticketWithholding(BigDecimal payout, BigDecimal stake, BigDecimal pct, BigDecimal threshold,
                                               BigDecimal odds) {
        BigDecimal winnings = payout.subtract(stake);
        if (pct.signum() <= 0 || winnings.compareTo(threshold) <= 0 || payout.compareTo(stake.multiply(odds)) < 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return percent(winnings, pct);
    }
}

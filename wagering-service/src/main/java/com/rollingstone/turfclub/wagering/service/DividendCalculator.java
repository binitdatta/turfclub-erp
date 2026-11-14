package com.rollingstone.turfclub.wagering.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.rollingstone.turfclub.wagering.domain.BetType;

/**
 * Pari-mutuel settlement of one pool - pure arithmetic, no I/O (unit-testable).
 * <ol>
 *   <li>Tickets with a scratched runner are refunded and leave the pool.</li>
 *   <li>gross = stakes of the remaining tickets; takeout = gross x takeout% (half-up to the cent); net = gross - takeout.</li>
 *   <li>Winning combinations follow the certified positions, dead heats included (positions read 1, 1, 3):
 *       an ordered pick wins when its runners' positions do not decrease and the i-th pick finished i-th or better
 *       (so both "1-2" and "2-1" win an EXACTA when 1 and 2 dead-heat for first). QUINELLA sorts the pick by position first.</li>
 *   <li>WIN / EXACTA / QUINELLA / TRIFECTA: the net pool is shared equally between the winning combinations that were
 *       backed; dividend per 1.00 = share / stake on that combination.
 *       PLACE / SHOW: the profit (net - stakes on the placed runners) is shared equally between the backed placed runners;
 *       dividend = 1.00 + share / stake on that runner.</li>
 *   <li>Dividends are rounded down to the cent (the difference is breakage, kept by the club) and never below 1.00
 *       (a "minus pool": the club tops it up).</li>
 *   <li>No ticket on any winning combination: every ticket is refunded.</li>
 * </ol>
 */
public final class DividendCalculator {

    public static final BigDecimal UNIT = new BigDecimal("1.00");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** A ticket: stake and the selected entry ids in order. */
    public record Bet(Long ticketId, BigDecimal stake, List<Long> entryIds) {
    }

    /** A runner of the race: saddlecloth label, certified position (null = unplaced or disqualified), scratched. */
    public record Runner(Long entryId, String cloth, Integer position, boolean scratched) {
    }

    public record Dividend(String combination, BigDecimal stakeOnCombination, BigDecimal dividend) {
    }

    public record Outcome(BigDecimal gross, BigDecimal takeout, BigDecimal net, BigDecimal payable,
                          List<Long> refunded, Map<Long, BigDecimal> payouts, List<Long> losers,
                          List<Dividend> dividends, String note) {

        /** net - payable: positive = breakage kept, negative = minus pool topped up. */
        public BigDecimal breakage() {
            return net.subtract(payable);
        }
    }

    private DividendCalculator() {
    }

    public static Outcome settle(BetType type, BigDecimal takeoutPct, List<Bet> bets, Map<Long, Runner> runners) {
        List<Long> refunded = new ArrayList<>();
        List<Bet> live = new ArrayList<>();
        for (Bet bet : bets) {
            boolean scratched = bet.entryIds().stream().anyMatch(id -> {
                Runner r = runners.get(id);
                return r == null || r.scratched();
            });
            if (scratched) {
                refunded.add(bet.ticketId());
            } else {
                live.add(bet);
            }
        }

        // winning stakes per combination (insertion order = order of the result)
        Map<String, BigDecimal> winningStakes = new LinkedHashMap<>();
        Map<Long, String> winningCombination = new LinkedHashMap<>();
        List<Long> losers = new ArrayList<>();
        for (Bet bet : live) {
            if (wins(type, bet.entryIds(), runners)) {
                String key = combination(type, bet.entryIds(), runners);
                winningStakes.merge(key, bet.stake(), BigDecimal::add);
                winningCombination.put(bet.ticketId(), key);
            } else {
                losers.add(bet.ticketId());
            }
        }

        if (winningStakes.isEmpty()) {
            // nobody backed the result: the whole pool is refunded
            for (Bet bet : live) {
                refunded.add(bet.ticketId());
            }
            BigDecimal zero = BigDecimal.ZERO.setScale(2);
            return new Outcome(zero, zero, zero, zero, refunded, Map.of(), List.of(), List.of(),
                    live.isEmpty() ? "No tickets in the pool." : "No ticket on the winning combination - all stakes refunded.");
        }

        BigDecimal gross = live.stream().map(Bet::stake).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal takeout = gross.multiply(takeoutPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal net = gross.subtract(takeout);
        int combinations = winningStakes.size();

        Map<String, BigDecimal> dividendByCombination = new LinkedHashMap<>();
        List<Dividend> dividends = new ArrayList<>();
        if (type.isPlacePool()) {
            BigDecimal winningTotal = winningStakes.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal profit = net.subtract(winningTotal);
            for (Map.Entry<String, BigDecimal> e : winningStakes.entrySet()) {
                BigDecimal dividend = UNIT;
                if (profit.signum() > 0) {
                    BigDecimal share = profit.divide(BigDecimal.valueOf(combinations), 10, RoundingMode.DOWN);
                    dividend = UNIT.add(share.divide(e.getValue(), 2, RoundingMode.DOWN));
                }
                dividendByCombination.put(e.getKey(), dividend);
                dividends.add(new Dividend(e.getKey(), e.getValue(), dividend));
            }
        } else {
            BigDecimal share = net.divide(BigDecimal.valueOf(combinations), 10, RoundingMode.DOWN);
            for (Map.Entry<String, BigDecimal> e : winningStakes.entrySet()) {
                BigDecimal dividend = share.divide(e.getValue(), 2, RoundingMode.DOWN).max(UNIT);
                dividendByCombination.put(e.getKey(), dividend);
                dividends.add(new Dividend(e.getKey(), e.getValue(), dividend));
            }
        }

        Map<Long, BigDecimal> payouts = new LinkedHashMap<>();
        BigDecimal payable = BigDecimal.ZERO.setScale(2);
        for (Bet bet : live) {
            String key = winningCombination.get(bet.ticketId());
            if (key != null) {
                BigDecimal payout = payout(bet.stake(), dividendByCombination.get(key));
                payouts.put(bet.ticketId(), payout);
                payable = payable.add(payout);
            }
        }
        String note = combinations > 1 ? "Dead heat / several placed runners: " + combinations + " winning combinations." : null;
        return new Outcome(gross, takeout, net, payable, refunded, payouts, losers, dividends, note);
    }

    /** stake / 1.00 x dividend, rounded down to the cent. */
    public static BigDecimal payout(BigDecimal stake, BigDecimal dividend) {
        return stake.multiply(dividend).divide(UNIT, 2, RoundingMode.DOWN);
    }

    static boolean wins(BetType type, List<Long> entryIds, Map<Long, Runner> runners) {
        if (entryIds.size() != type.getSelections()) {
            return false;
        }
        List<Integer> positions = new ArrayList<>();
        for (Long id : entryIds) {
            Runner r = runners.get(id);
            if (r == null || r.position() == null) {
                return false;
            }
            positions.add(r.position());
        }
        if (type.isSingleRunner()) {
            return positions.get(0) <= type.getPlaces();
        }
        if (!type.isOrdered()) {
            positions.sort(Comparator.naturalOrder());
        }
        for (int i = 0; i < positions.size(); i++) {
            if (positions.get(i) > i + 1) {
                return false;
            }
            if (i > 0 && positions.get(i) < positions.get(i - 1)) {
                return false;
            }
        }
        return true;
    }

    /** "3", "3-5", "3/5" (quinella, sorted), "3-5-1". */
    public static String combination(BetType type, List<Long> entryIds, Map<Long, Runner> runners) {
        List<String> cloths = new ArrayList<>();
        for (Long id : entryIds) {
            Runner r = runners.get(id);
            cloths.add(r == null || r.cloth() == null ? "E" + id : r.cloth());
        }
        if (type.isSingleRunner()) {
            return cloths.get(0);
        }
        if (!type.isOrdered()) {
            cloths.sort(DividendCalculator::compareCloth);
            return String.join("/", cloths);
        }
        return String.join("-", cloths);
    }

    static int compareCloth(String a, String b) {
        try {
            return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
        } catch (NumberFormatException ex) {
            return a.compareTo(b);
        }
    }
}

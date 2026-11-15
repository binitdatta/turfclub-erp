"""BigDecimal arithmetic as the services do it (HALF_UP to the cent, DOWN for dividends)."""
from decimal import ROUND_DOWN, ROUND_HALF_UP, Decimal

CENT = Decimal("0.01")
ZERO = Decimal("0.00")
HUNDRED = Decimal("100")
UNIT = Decimal("1.00")


def D(x):
    return x if isinstance(x, Decimal) else Decimal(str(x))


def half_up(x, places=CENT):
    return D(x).quantize(places, rounding=ROUND_HALF_UP)


def down(x, places=CENT):
    return D(x).quantize(places, rounding=ROUND_DOWN)


def percent(amount, pct):
    """amount x pct / 100, half-up to the cent (PrizeCalculator.percent)."""
    return half_up(D(amount) * D(pct) / HUNDRED)


def split(amount, weights):
    """PrizeCalculator.split: by weights, half-up; the rounding difference goes to the first share."""
    weights = [D(w) for w in weights]
    total = sum(weights, Decimal(0))
    if not weights or total <= 0:
        return []
    shares = [half_up(D(amount) * w / total) for w in weights]
    shares[0] += half_up(amount) - sum(shares, Decimal(0))
    return shares


# ---------------------------------------------------------------- DividendCalculator (wagering-service)
SELECTIONS = {"WIN": 1, "PLACE": 1, "SHOW": 1, "EXACTA": 2, "QUINELLA": 2, "TRIFECTA": 3}
PLACES = {"WIN": 1, "PLACE": 2, "SHOW": 3}
ORDERED = {"EXACTA", "TRIFECTA"}


def _wins(bet_type, entry_ids, runners):
    if len(entry_ids) != SELECTIONS[bet_type]:
        return False
    positions = []
    for e in entry_ids:
        r = runners.get(e)
        if r is None or r["position"] is None:
            return False
        positions.append(r["position"])
    if bet_type in PLACES:
        return positions[0] <= PLACES[bet_type]
    if bet_type not in ORDERED:
        positions.sort()
    for i, p in enumerate(positions):
        if p > i + 1:
            return False
        if i > 0 and p < positions[i - 1]:
            return False
    return True


def _cloth_key(c):
    try:
        return (0, int(c), "")
    except ValueError:
        return (1, 0, c)


def combination(bet_type, entry_ids, runners):
    cloths = [str(runners[e]["cloth"]) if e in runners and runners[e]["cloth"] is not None else "E%d" % e for e in entry_ids]
    if bet_type in PLACES:
        return cloths[0]
    if bet_type not in ORDERED:
        return "/".join(sorted(cloths, key=_cloth_key))
    return "-".join(cloths)


def settle(bet_type, takeout_pct, bets, runners):
    """bets: [(ticket_id, stake, [entry ids])]; runners: {entry_id: {cloth, position, scratched}}.
    Returns dict(gross, takeout, net, payable, refunded, payouts{ticket: amount}, losers, dividends[(combo, stake, div)])."""
    refunded, live = [], []
    for t, stake, ids in bets:
        if any(e not in runners or runners[e]["scratched"] for e in ids):
            refunded.append(t)
        else:
            live.append((t, stake, ids))
    winning_stakes, winning_combo, losers = {}, {}, []
    for t, stake, ids in live:
        if _wins(bet_type, ids, runners):
            key = combination(bet_type, ids, runners)
            winning_stakes[key] = winning_stakes.get(key, Decimal(0)) + stake
            winning_combo[t] = key
        else:
            losers.append(t)
    if not winning_stakes:
        refunded.extend(t for t, _, _ in live)
        return dict(gross=ZERO, takeout=ZERO, net=ZERO, payable=ZERO, refunded=refunded, payouts={}, losers=[],
                    dividends=[], all_refunded=True)
    gross = half_up(sum((s for _, s, _ in live), Decimal(0)))
    takeout = half_up(gross * D(takeout_pct) / HUNDRED)
    net = gross - takeout
    n = len(winning_stakes)
    div_by = {}
    dividends = []
    if bet_type in ("PLACE", "SHOW"):
        winning_total = sum(winning_stakes.values(), Decimal(0))
        profit = net - winning_total
        for key, st in winning_stakes.items():
            dividend = UNIT
            if profit > 0:
                share = down(profit / n, Decimal("1E-10"))
                dividend = UNIT + down(share / st)
            div_by[key] = dividend
            dividends.append((key, st, dividend))
    else:
        share = down(net / n, Decimal("1E-10"))
        for key, st in winning_stakes.items():
            dividend = max(down(share / st), UNIT)
            div_by[key] = dividend
            dividends.append((key, st, dividend))
    payouts, payable = {}, ZERO
    for t, stake, ids in live:
        key = winning_combo.get(t)
        if key is not None:
            p = down(stake * div_by[key] / UNIT)
            payouts[t] = p
            payable += p
    return dict(gross=gross, takeout=takeout, net=net, payable=payable, refunded=refunded, payouts=payouts,
                losers=losers, dividends=dividends, all_refunded=False)


def horse_prizes(schedule, placed):
    """PrizeCalculator.horsePrizes: schedule {position: amount}; placed [(entry_id, position)]."""
    by_pos = {}
    for entry_id, pos in sorted(placed, key=lambda p: (p[1], p[0])):
        by_pos.setdefault(pos, []).append(entry_id)
    prizes = {}
    for pos, tied in by_pos.items():
        pot = sum((schedule.get(pos + i, Decimal(0)) for i in range(len(tied))), Decimal(0))
        if pot == 0:
            continue
        for e, s in zip(tied, split(pot, [1] * len(tied))):
            prizes[e] = s
    return prizes


def ticket_withholding(payout, stake, pct, threshold, odds):
    winnings = payout - stake
    if D(pct) <= 0 or winnings <= D(threshold) or payout < stake * D(odds):
        return ZERO
    return percent(winnings, pct)

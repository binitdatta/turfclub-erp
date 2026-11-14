package com.rollingstone.turfclub.wagering.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** wagering.betting_pool - one pari-mutuel pool per race and bet type. opened_at / closed_at are UTC. */
@Entity
@Table(name = "betting_pool", catalog = "wagering")
public class BettingPool extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "race_id", nullable = false, updatable = false)
    private RaceRef race;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "bet_type", nullable = false, updatable = false)
    private String betType;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "takeout_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal takeoutPct;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = PoolStatus.OPEN.name();

    @Column(name = "opened_at")
    private LocalDateTime openedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    public BetType betTypeEnum() {
        return BetType.valueOf(betType);
    }

    public PoolStatus statusEnum() {
        return PoolStatus.valueOf(status);
    }

    public boolean is(PoolStatus s) {
        return s.name().equals(status);
    }

    /** "R3 Rollingstone Stakes WIN" */
    public String getLabel() {
        return (race == null ? "" : race.getLabel() + " ") + betType;
    }

    public RaceRef getRace() { return race; }
    public void setRace(RaceRef race) { this.race = race; }
    public String getBetType() { return betType; }
    public void setBetType(String betType) { this.betType = betType; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getTakeoutPct() { return takeoutPct; }
    public void setTakeoutPct(BigDecimal takeoutPct) { this.takeoutPct = takeoutPct; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getOpenedAt() { return openedAt; }
    public void setOpenedAt(LocalDateTime openedAt) { this.openedAt = openedAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }
}

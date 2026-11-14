package com.rollingstone.turfclub.prizes.domain;

import java.math.BigDecimal;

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

/** prizes_settlement.prize_schedule - prize money for one finishing position of a race (fixed once awarded). */
@Entity
@Table(name = "prize_schedule", catalog = "prizes_settlement")
public class PrizeSchedule extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "race_id", nullable = false, updatable = false)
    private RaceRef race;

    @Column(name = "finish_position", nullable = false, updatable = false)
    private Short finishPosition;

    @Column(name = "prize_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal prizeAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    public RaceRef getRace() { return race; }
    public void setRace(RaceRef race) { this.race = race; }
    public Short getFinishPosition() { return finishPosition; }
    public void setFinishPosition(Short finishPosition) { this.finishPosition = finishPosition; }
    public BigDecimal getPrizeAmount() { return prizeAmount; }
    public void setPrizeAmount(BigDecimal prizeAmount) { this.prizeAmount = prizeAmount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}

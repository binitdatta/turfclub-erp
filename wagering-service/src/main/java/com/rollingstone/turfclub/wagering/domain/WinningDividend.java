package com.rollingstone.turfclub.wagering.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * wagering.winning_dividend - the declared dividend of one winning combination (saddlecloth numbers:
 * "3" WIN/PLACE/SHOW, "3-5" EXACTA, "3/5" QUINELLA, "3-5-1" TRIFECTA), per unit_stake (1.00), stake included.
 * A ticket pays stake / unit_stake x dividend_amount.
 */
@Entity
@Table(name = "winning_dividend", catalog = "wagering")
public class WinningDividend extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pool_settlement_id", nullable = false, updatable = false)
    private PoolSettlement settlement;

    @Column(name = "winning_combination", nullable = false, length = 200)
    private String winningCombination;

    @Column(name = "unit_stake", nullable = false, precision = 18, scale = 2)
    private BigDecimal unitStake;

    @Column(name = "dividend_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal dividendAmount;

    public PoolSettlement getSettlement() { return settlement; }
    public void setSettlement(PoolSettlement settlement) { this.settlement = settlement; }
    public String getWinningCombination() { return winningCombination; }
    public void setWinningCombination(String winningCombination) { this.winningCombination = winningCombination; }
    public BigDecimal getUnitStake() { return unitStake; }
    public void setUnitStake(BigDecimal unitStake) { this.unitStake = unitStake; }
    public BigDecimal getDividendAmount() { return dividendAmount; }
    public void setDividendAmount(BigDecimal dividendAmount) { this.dividendAmount = dividendAmount; }
}

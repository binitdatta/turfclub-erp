package com.rollingstone.turfclub.wagering.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * wagering.pool_settlement - one per settled pool (immutable, trg_pool_settlement_guard_*).
 * gross_handle = stakes of the tickets that took part (refunds excluded) = takeout_amount + net_pool.
 * settled_at is UTC.
 */
@Entity
@Table(name = "pool_settlement", catalog = "wagering")
public class PoolSettlement extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pool_id", nullable = false, updatable = false)
    private BettingPool pool;

    @Column(name = "gross_handle", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossHandle;

    @Column(name = "takeout_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal takeoutAmount;

    @Column(name = "net_pool", nullable = false, precision = 18, scale = 2)
    private BigDecimal netPool;

    @Column(name = "settled_at", nullable = false)
    private LocalDateTime settledAt;

    @Column(name = "settlement_ref", nullable = false, length = 80)
    private String settlementRef;

    public BettingPool getPool() { return pool; }
    public void setPool(BettingPool pool) { this.pool = pool; }
    public BigDecimal getGrossHandle() { return grossHandle; }
    public void setGrossHandle(BigDecimal grossHandle) { this.grossHandle = grossHandle; }
    public BigDecimal getTakeoutAmount() { return takeoutAmount; }
    public void setTakeoutAmount(BigDecimal takeoutAmount) { this.takeoutAmount = takeoutAmount; }
    public BigDecimal getNetPool() { return netPool; }
    public void setNetPool(BigDecimal netPool) { this.netPool = netPool; }
    public LocalDateTime getSettledAt() { return settledAt; }
    public void setSettledAt(LocalDateTime settledAt) { this.settledAt = settledAt; }
    public String getSettlementRef() { return settlementRef; }
    public void setSettlementRef(String settlementRef) { this.settlementRef = settlementRef; }
}

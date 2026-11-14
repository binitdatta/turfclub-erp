package com.rollingstone.turfclub.wagering.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * wagering.wager_ticket. sold_at is UTC. The idempotency key makes a retried sale (kiosk timeout, double
 * click) return the ticket already issued instead of selling a second one. Pool, number, stake and key never
 * change (trg_wager_ticket_guard_upd).
 */
@Entity
@Table(name = "wager_ticket", catalog = "wagering")
public class WagerTicket extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pool_id", nullable = false, updatable = false)
    private BettingPool pool;

    @Column(name = "ticket_number", nullable = false, length = 80, updatable = false)
    private String ticketNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchaser_party_id")
    private PartyRef purchaser;

    @Column(name = "sold_at", nullable = false, updatable = false)
    private LocalDateTime soldAt;

    @Column(name = "stake_amount", nullable = false, precision = 18, scale = 2, updatable = false)
    private BigDecimal stakeAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = TicketStatus.ISSUED.name();

    @Column(name = "channel", nullable = false, length = 30, updatable = false)
    private String channel;

    @Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
    private String idempotencyKey;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.PERSIST)
    @OrderBy("legNo, selectionOrder")
    private List<TicketSelection> selections = new ArrayList<>();

    public boolean is(TicketStatus s) {
        return s.name().equals(status);
    }

    public BettingPool getPool() { return pool; }
    public void setPool(BettingPool pool) { this.pool = pool; }
    public String getTicketNumber() { return ticketNumber; }
    public void setTicketNumber(String ticketNumber) { this.ticketNumber = ticketNumber; }
    public PartyRef getPurchaser() { return purchaser; }
    public void setPurchaser(PartyRef purchaser) { this.purchaser = purchaser; }
    public LocalDateTime getSoldAt() { return soldAt; }
    public void setSoldAt(LocalDateTime soldAt) { this.soldAt = soldAt; }
    public BigDecimal getStakeAmount() { return stakeAmount; }
    public void setStakeAmount(BigDecimal stakeAmount) { this.stakeAmount = stakeAmount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public List<TicketSelection> getSelections() { return selections; }
}

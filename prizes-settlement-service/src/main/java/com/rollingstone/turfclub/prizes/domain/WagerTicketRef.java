package com.rollingstone.turfclub.prizes.domain;

import java.math.BigDecimal;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of wagering.wager_ticket (owned by wagering-service) for payout grids and search. */
@Entity(name = "WagerTicketRef")
@Immutable
@Table(name = "wager_ticket", catalog = "wagering")
public class WagerTicketRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "ticket_number")
    private String ticketNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pool_id")
    private BettingPoolRef pool;

    @Column(name = "stake_amount")
    private BigDecimal stakeAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency")
    private String currency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected WagerTicketRef() {
    }

    public Long getId() { return id; }
    public String getTicketNumber() { return ticketNumber; }
    public BettingPoolRef getPool() { return pool; }
    public BigDecimal getStakeAmount() { return stakeAmount; }
    public String getCurrency() { return currency; }
    public String getStatus() { return status; }
}

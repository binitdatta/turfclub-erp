package com.rollingstone.turfclub.prizes.domain;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.RaceRef;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of wagering.betting_pool (owned by wagering-service). */
@Entity(name = "BettingPoolRef")
@Immutable
@Table(name = "betting_pool", catalog = "wagering")
public class BettingPoolRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "race_id")
    private RaceRef race;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "bet_type")
    private String betType;

    protected BettingPoolRef() {
    }

    public Long getId() { return id; }
    public RaceRef getRace() { return race; }
    public String getBetType() { return betType; }
}

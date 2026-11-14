package com.rollingstone.turfclub.horse.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * horse_registry.horse_ownership - one owner's share for a period. All shares in force on any day
 * total 100 % (OwnershipService writes complete structures; trg_horse_ownership_guard_* backs it up).
 */
@Entity
@Table(name = "horse_ownership", catalog = "horse_registry")
public class HorseOwnership extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false, updatable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_party_id", nullable = false, updatable = false)
    private PartyRef owner;

    @Column(name = "ownership_pct", nullable = false, precision = 7, scale = 4)
    private BigDecimal ownershipPct;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    /** True when the share is in force on the given day. */
    public boolean isInForceOn(LocalDate day) {
        return !effectiveFrom.isAfter(day) && (effectiveTo == null || !effectiveTo.isBefore(day));
    }

    public Horse getHorse() { return horse; }
    public void setHorse(Horse horse) { this.horse = horse; }
    public PartyRef getOwner() { return owner; }
    public void setOwner(PartyRef owner) { this.owner = owner; }
    public BigDecimal getOwnershipPct() { return ownershipPct; }
    public void setOwnershipPct(BigDecimal ownershipPct) { this.ownershipPct = ownershipPct; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public LocalDate getEffectiveTo() { return effectiveTo; }
    public void setEffectiveTo(LocalDate effectiveTo) { this.effectiveTo = effectiveTo; }
}

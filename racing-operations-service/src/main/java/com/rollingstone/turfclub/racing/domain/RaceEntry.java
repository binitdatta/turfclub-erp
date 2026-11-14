package com.rollingstone.turfclub.racing.domain;

import java.math.BigDecimal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.HorseRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** racing_operations.race_entry - a runner. saddlecloth_no / draw_no are SMALLINT UNSIGNED (Short). */
@Entity
@Table(name = "race_entry", catalog = "racing_operations")
public class RaceEntry extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "race_id", nullable = false, updatable = false)
    private Race race;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false, updatable = false)
    private HorseRef horse;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "jockey_party_id")
    private PartyRef jockey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trainer_party_id")
    private PartyRef trainer;

    @Column(name = "saddlecloth_no")
    private Short saddleclothNo;

    @Column(name = "draw_no")
    private Short drawNo;

    @Column(name = "carried_weight_kg", precision = 5, scale = 2)
    private BigDecimal carriedWeightKg;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = EntryStatus.ENTERED.name();

    public EntryStatus statusEnum() {
        return EntryStatus.valueOf(status);
    }

    public boolean isLive() {
        return EntryStatus.isLive(status);
    }

    /** "ENT-12" - source reference of the entry-fee accounting event. */
    public String getReference() {
        return "ENT-" + getId();
    }

    public Race getRace() { return race; }
    public void setRace(Race race) { this.race = race; }
    public HorseRef getHorse() { return horse; }
    public void setHorse(HorseRef horse) { this.horse = horse; }
    public PartyRef getJockey() { return jockey; }
    public void setJockey(PartyRef jockey) { this.jockey = jockey; }
    public PartyRef getTrainer() { return trainer; }
    public void setTrainer(PartyRef trainer) { this.trainer = trainer; }
    public Short getSaddleclothNo() { return saddleclothNo; }
    public void setSaddleclothNo(Short saddleclothNo) { this.saddleclothNo = saddleclothNo; }
    public Short getDrawNo() { return drawNo; }
    public void setDrawNo(Short drawNo) { this.drawNo = drawNo; }
    public BigDecimal getCarriedWeightKg() { return carriedWeightKg; }
    public void setCarriedWeightKg(BigDecimal carriedWeightKg) { this.carriedWeightKg = carriedWeightKg; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

package com.rollingstone.turfclub.participant.domain;

import java.time.LocalDate;

import com.rollingstone.turfclub.common.lookup.HorseRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** racing_participants.horse_trainer_assignment - one trainer per horse at a time (no overlaps). */
@Entity
@Table(name = "horse_trainer_assignment", catalog = "racing_participants")
public class HorseTrainerAssignment extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false, updatable = false)
    private HorseRef horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trainer_party_id", nullable = false, updatable = false)
    private PartyRef trainer;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    public boolean isCurrentOn(LocalDate day) {
        return !startDate.isAfter(day) && (endDate == null || !endDate.isBefore(day));
    }

    public HorseRef getHorse() { return horse; }
    public void setHorse(HorseRef horse) { this.horse = horse; }
    public PartyRef getTrainer() { return trainer; }
    public void setTrainer(PartyRef trainer) { this.trainer = trainer; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
}

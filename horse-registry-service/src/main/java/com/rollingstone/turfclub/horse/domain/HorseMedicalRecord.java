package com.rollingstone.turfclub.horse.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * horse_registry.horse_medical_record. withdrawal_until marks a medical withdrawal (drug
 * treatment, injury): the horse may not race before that moment (checked by race entry, Stage 4).
 */
@Entity
@Table(name = "horse_medical_record", catalog = "horse_registry")
public class HorseMedicalRecord extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false, updatable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "veterinarian_party_id")
    private PartyRef veterinarian;

    @Column(name = "recorded_on", nullable = false)
    private LocalDate recordedOn;

    @Column(name = "record_type", nullable = false, length = 60)
    private String recordType;

    /** TEXT column - columnDefinition keeps Hibernate's schema validation exact. */
    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "withdrawal_until")
    private LocalDateTime withdrawalUntil;

    public boolean isWithdrawnAt(LocalDateTime moment) {
        return withdrawalUntil != null && withdrawalUntil.isAfter(moment);
    }

    public Horse getHorse() { return horse; }
    public void setHorse(Horse horse) { this.horse = horse; }
    public PartyRef getVeterinarian() { return veterinarian; }
    public void setVeterinarian(PartyRef veterinarian) { this.veterinarian = veterinarian; }
    public LocalDate getRecordedOn() { return recordedOn; }
    public void setRecordedOn(LocalDate recordedOn) { this.recordedOn = recordedOn; }
    public String getRecordType() { return recordType; }
    public void setRecordType(String recordType) { this.recordType = recordType; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LocalDateTime getWithdrawalUntil() { return withdrawalUntil; }
    public void setWithdrawalUntil(LocalDateTime withdrawalUntil) { this.withdrawalUntil = withdrawalUntil; }
}

package com.rollingstone.turfclub.common.lookup;

import java.time.LocalDateTime;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of racing_operations.race_result (prize awards point at the certified result row). */
@Entity(name = "RaceResultRef")
@Immutable
@Table(name = "race_result", catalog = "racing_operations")
public class RaceResultRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entry_id")
    private RaceEntryRef entry;

    @Column(name = "finish_position")
    private Short finishPosition;

    @Column(name = "official_at")
    private LocalDateTime officialAt;

    @Column(name = "disqualified")
    private Boolean disqualified;

    protected RaceResultRef() {
    }

    public Long getId() { return id; }
    public RaceEntryRef getEntry() { return entry; }
    public Short getFinishPosition() { return finishPosition; }
    public LocalDateTime getOfficialAt() { return officialAt; }
    public Boolean getDisqualified() { return disqualified; }
}

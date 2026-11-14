package com.rollingstone.turfclub.racing.domain;

import java.time.LocalDateTime;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * racing_operations.race_result - one row per runner. official_at is set when the stewards certify the
 * race; from then on trg_race_result_official_* make the row immutable (26_stage4.sql).
 * finish_position SMALLINT UNSIGNED (Short), finish_time_ms INT UNSIGNED (Integer), steward_notes TEXT.
 */
@Entity
@Table(name = "race_result", catalog = "racing_operations")
public class RaceResult extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entry_id", nullable = false, updatable = false)
    private RaceEntry entry;

    @Column(name = "finish_position")
    private Short finishPosition;

    @Column(name = "finish_time_ms")
    private Integer finishTimeMs;

    @Column(name = "official_at")
    private LocalDateTime officialAt;

    @Column(name = "disqualified", nullable = false)
    private Boolean disqualified = Boolean.FALSE;

    @Column(name = "steward_notes", columnDefinition = "TEXT")
    private String stewardNotes;

    public boolean isOfficial() {
        return officialAt != null;
    }

    /** 72345 -> "1:12.345" */
    public String getFinishTimeText() {
        return formatTime(finishTimeMs);
    }

    public static String formatTime(Integer ms) {
        if (ms == null) {
            return "";
        }
        int minutes = ms / 60000;
        int seconds = (ms % 60000) / 1000;
        int millis = ms % 1000;
        return String.format("%d:%02d.%03d", minutes, seconds, millis);
    }

    public RaceEntry getEntry() { return entry; }
    public void setEntry(RaceEntry entry) { this.entry = entry; }
    public Short getFinishPosition() { return finishPosition; }
    public void setFinishPosition(Short finishPosition) { this.finishPosition = finishPosition; }
    public Integer getFinishTimeMs() { return finishTimeMs; }
    public void setFinishTimeMs(Integer finishTimeMs) { this.finishTimeMs = finishTimeMs; }
    public LocalDateTime getOfficialAt() { return officialAt; }
    public void setOfficialAt(LocalDateTime officialAt) { this.officialAt = officialAt; }
    public Boolean getDisqualified() { return disqualified; }
    public void setDisqualified(Boolean disqualified) { this.disqualified = disqualified; }
    public String getStewardNotes() { return stewardNotes; }
    public void setStewardNotes(String stewardNotes) { this.stewardNotes = stewardNotes; }
}

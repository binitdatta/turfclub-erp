package com.rollingstone.turfclub.racing.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * racing_operations.race. scheduled_start is the venue's local wall-clock time (race cards are printed
 * in local time); cut-offs compare it with "now" in the venue's time zone.
 * race_no is SMALLINT UNSIGNED and distance_m INT UNSIGNED - mapped as Short / Integer for schema validation.
 */
@Entity
@Table(name = "race", catalog = "racing_operations")
public class Race extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meeting_id", nullable = false, updatable = false)
    private RaceMeeting meeting;

    @Column(name = "race_no", nullable = false, updatable = false)
    private Short raceNo;

    @Column(name = "race_name", nullable = false, length = 200)
    private String raceName;

    @Column(name = "scheduled_start", nullable = false)
    private LocalDateTime scheduledStart;

    @Column(name = "distance_m", nullable = false)
    private Integer distanceM;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "surface", nullable = false)
    private String surface;

    @Column(name = "purse_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal purseAmount = BigDecimal.ZERO;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = RaceStatus.SCHEDULED.name();

    public RaceStatus statusEnum() {
        return RaceStatus.valueOf(status);
    }

    public boolean is(RaceStatus s) {
        return s.name().equals(status);
    }

    /** "R3 Rollingstone Stakes" */
    public String getLabel() {
        return "R" + raceNo + " " + raceName;
    }

    public Integer getRaceNoValue() { return raceNo == null ? null : raceNo.intValue(); }
    public RaceMeeting getMeeting() { return meeting; }
    public void setMeeting(RaceMeeting meeting) { this.meeting = meeting; }
    public Short getRaceNo() { return raceNo; }
    public void setRaceNo(Short raceNo) { this.raceNo = raceNo; }
    public String getRaceName() { return raceName; }
    public void setRaceName(String raceName) { this.raceName = raceName; }
    public LocalDateTime getScheduledStart() { return scheduledStart; }
    public void setScheduledStart(LocalDateTime scheduledStart) { this.scheduledStart = scheduledStart; }
    public Integer getDistanceM() { return distanceM; }
    public void setDistanceM(Integer distanceM) { this.distanceM = distanceM; }
    public String getSurface() { return surface; }
    public void setSurface(String surface) { this.surface = surface; }
    public BigDecimal getPurseAmount() { return purseAmount; }
    public void setPurseAmount(BigDecimal purseAmount) { this.purseAmount = purseAmount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

package com.rollingstone.turfclub.common.lookup;

import java.math.BigDecimal;
import java.time.LocalDateTime;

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

/**
 * Read-only view of racing_operations.race (wagering pools, prize schedules). scheduled_start is venue
 * wall-clock time - compare it with {@link VenueRef#localNow()}. Only racing-operations-service writes races;
 * settlement decisions use its REST API (certified results).
 */
@Entity(name = "RaceRef")
@Immutable
@Table(name = "race", catalog = "racing_operations")
public class RaceRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meeting_id")
    private RaceMeetingRef meeting;

    @Column(name = "race_no")
    private Short raceNo;

    @Column(name = "race_name")
    private String raceName;

    @Column(name = "scheduled_start")
    private LocalDateTime scheduledStart;

    @Column(name = "distance_m")
    private Integer distanceM;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "surface")
    private String surface;

    @Column(name = "purse_amount")
    private BigDecimal purseAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected RaceRef() {
    }

    /** Still taking bets / entries: SCHEDULED or DECLARED. */
    public boolean isBeforeStart() {
        return "SCHEDULED".equals(status) || "DECLARED".equals(status);
    }

    public boolean isOfficial() {
        return "OFFICIAL".equals(status);
    }

    public boolean isCancelled() {
        return "CANCELLED".equals(status);
    }

    /** "R3 Rollingstone Stakes" */
    public String getLabel() {
        return "R" + raceNo + " " + raceName;
    }

    /** "MAIN-20261107 R3 Rollingstone Stakes" */
    public String getFullLabel() {
        return (meeting == null ? "" : meeting.getMeetingCode() + " ") + getLabel();
    }

    public Long getId() { return id; }
    public RaceMeetingRef getMeeting() { return meeting; }
    public Short getRaceNo() { return raceNo; }
    public String getRaceName() { return raceName; }
    public LocalDateTime getScheduledStart() { return scheduledStart; }
    public Integer getDistanceM() { return distanceM; }
    public String getSurface() { return surface; }
    public BigDecimal getPurseAmount() { return purseAmount; }
    public String getStatus() { return status; }
}

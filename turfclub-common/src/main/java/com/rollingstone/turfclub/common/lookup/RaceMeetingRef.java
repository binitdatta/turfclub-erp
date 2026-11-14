package com.rollingstone.turfclub.common.lookup;

import java.time.LocalDate;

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

/** Read-only view of racing_operations.race_meeting (wagering, prizes). Only racing-operations-service writes meetings. */
@Entity(name = "RaceMeetingRef")
@Immutable
@Table(name = "race_meeting", catalog = "racing_operations")
public class RaceMeetingRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id")
    private VenueRef venue;

    @Column(name = "meeting_code")
    private String meetingCode;

    @Column(name = "meeting_date")
    private LocalDate meetingDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected RaceMeetingRef() {
    }

    public Long getId() { return id; }
    public VenueRef getVenue() { return venue; }
    public String getMeetingCode() { return meetingCode; }
    public LocalDate getMeetingDate() { return meetingDate; }
    public String getStatus() { return status; }
}

package com.rollingstone.turfclub.racing.domain;

import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** racing_operations.race_meeting - one race day at a venue (only on an open business-calendar day). */
@Entity
@Table(name = "race_meeting", catalog = "racing_operations")
public class RaceMeeting extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false, updatable = false)
    private VenueRef venue;

    @Column(name = "meeting_code", nullable = false, length = 40, updatable = false)
    private String meetingCode;

    @Column(name = "meeting_date", nullable = false, updatable = false)
    private LocalDate meetingDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = MeetingStatus.PLANNED.name();

    public MeetingStatus statusEnum() {
        return MeetingStatus.valueOf(status);
    }

    public boolean isEditable() {
        return MeetingStatus.PLANNED.name().equals(status) || MeetingStatus.OPEN.name().equals(status);
    }

    public VenueRef getVenue() { return venue; }
    public void setVenue(VenueRef venue) { this.venue = venue; }
    public String getMeetingCode() { return meetingCode; }
    public void setMeetingCode(String meetingCode) { this.meetingCode = meetingCode; }
    public LocalDate getMeetingDate() { return meetingDate; }
    public void setMeetingDate(LocalDate meetingDate) { this.meetingDate = meetingDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

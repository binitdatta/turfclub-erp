package com.rollingstone.turfclub.racing.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only row of the reporting view racing_operations.v_race_card (20_reporting_views.sql). */
@Entity
@Immutable
@Table(name = "v_race_card", catalog = "racing_operations")
public class RaceCardRow {

    @Id
    @Column(name = "entry_id")
    private Long entryId;

    @Column(name = "meeting_date")
    private LocalDate meetingDate;

    @Column(name = "meeting_code")
    private String meetingCode;

    @Column(name = "race_no")
    private Short raceNo;

    @Column(name = "race_name")
    private String raceName;

    @Column(name = "scheduled_start")
    private LocalDateTime scheduledStart;

    @Column(name = "registration_no")
    private String registrationNo;

    @Column(name = "registered_name")
    private String registeredName;

    @Column(name = "saddlecloth_no")
    private Short saddleclothNo;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "entry_status")
    private String entryStatus;

    @Column(name = "jockey_name")
    private String jockeyName;

    @Column(name = "trainer_name")
    private String trainerName;

    protected RaceCardRow() {
    }

    public Long getEntryId() { return entryId; }
    public LocalDate getMeetingDate() { return meetingDate; }
    public String getMeetingCode() { return meetingCode; }
    public Short getRaceNo() { return raceNo; }
    public String getRaceName() { return raceName; }
    public LocalDateTime getScheduledStart() { return scheduledStart; }
    public String getRegistrationNo() { return registrationNo; }
    public String getRegisteredName() { return registeredName; }
    public Short getSaddleclothNo() { return saddleclothNo; }
    public String getEntryStatus() { return entryStatus; }
    public String getJockeyName() { return jockeyName; }
    public String getTrainerName() { return trainerName; }
}

package com.rollingstone.turfclub.racing.domain;

/**
 * racing_operations.race_meeting.status
 * <pre>PLANNED --open (card published)--> OPEN --complete--> COMPLETED;  PLANNED / OPEN --cancel--> CANCELLED</pre>
 */
public enum MeetingStatus {
    PLANNED, OPEN, COMPLETED, CANCELLED
}

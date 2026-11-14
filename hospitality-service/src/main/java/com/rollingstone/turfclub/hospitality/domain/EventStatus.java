package com.rollingstone.turfclub.hospitality.domain;

/**
 * hospitality.club_event.status (reference data CLUB_EVENT_STATUS): DRAFT --publish--> PUBLISHED <--> SOLD_OUT
 * (automatic when full / when places free up) --complete--> COMPLETED; DRAFT / PUBLISHED / SOLD_OUT --cancel--> CANCELLED.
 */
public enum EventStatus {
    DRAFT, PUBLISHED, SOLD_OUT, COMPLETED, CANCELLED
}

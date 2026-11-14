package com.rollingstone.turfclub.hospitality.domain;

import java.time.LocalDateTime;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * hospitality.club_event - start / end venue local time; capacity INT UNSIGNED (Integer); status is a VARCHAR from
 * CLUB_EVENT_STATUS. The price per attendee lives in the fee schedule (HOSPITALITY / EVENT_&lt;event code&gt;).
 */
@Entity
@Table(name = "club_event", catalog = "hospitality")
public class ClubEvent extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outlet_id", nullable = false, updatable = false)
    private Outlet outlet;

    @Column(name = "event_code", nullable = false, length = 50, updatable = false)
    private String eventCode;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    @Column(name = "status", nullable = false, length = 30)
    private String status = EventStatus.DRAFT.name();

    public boolean is(EventStatus s) {
        return s.name().equals(status);
    }

    public boolean isTakingBookings() {
        return is(EventStatus.PUBLISHED);
    }

    public String getFeeCode() {
        return "EVENT_" + eventCode;
    }

    public Outlet getOutlet() { return outlet; }
    public void setOutlet(Outlet outlet) { this.outlet = outlet; }
    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public LocalDateTime getStartAt() { return startAt; }
    public void setStartAt(LocalDateTime startAt) { this.startAt = startAt; }
    public LocalDateTime getEndAt() { return endAt; }
    public void setEndAt(LocalDateTime endAt) { this.endAt = endAt; }
    public Integer getCapacity() { return capacity; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

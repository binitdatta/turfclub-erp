package com.rollingstone.turfclub.core.domain;

import java.time.LocalDate;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** enterprise_core.business_calendar - one row per venue per day (open/closed + notes). */
@Entity
@Table(name = "business_calendar", catalog = "enterprise_core")
public class BusinessCalendarDay extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private Venue venue;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "is_open", nullable = false)
    private Boolean openForBusiness = Boolean.TRUE;

    @Column(name = "notes", length = 250)
    private String notes;

    public Venue getVenue() {
        return venue;
    }

    public void setVenue(Venue venue) {
        this.venue = venue;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public void setBusinessDate(LocalDate businessDate) {
        this.businessDate = businessDate;
    }

    public Boolean getOpenForBusiness() {
        return openForBusiness;
    }

    public void setOpenForBusiness(Boolean openForBusiness) {
        this.openForBusiness = openForBusiness;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }
}

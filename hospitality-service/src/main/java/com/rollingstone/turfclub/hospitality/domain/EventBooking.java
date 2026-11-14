package com.rollingstone.turfclub.hospitality.domain;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** hospitality.event_booking - places at a club event for a member (with guests) or another party; attendees INT UNSIGNED. */
@Entity
@Table(name = "event_booking", catalog = "hospitality")
public class EventBooking extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false, updatable = false)
    private ClubEvent event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private MemberRef member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id")
    private PartyRef party;

    @Column(name = "attendees", nullable = false)
    private Integer attendees;

    @Column(name = "status", nullable = false, length = 30)
    private String status = BookingStatus.PENDING.name();

    public boolean is(BookingStatus s) {
        return s.name().equals(status);
    }

    /** "EB-12" - source reference of its accounting events */
    public String getReference() {
        return "EB-" + getId();
    }

    public String getBookedFor() {
        if (member != null) {
            return member.getLabel();
        }
        return party == null ? "" : party.getLabel();
    }

    /** Party charged: the member's party, else the booking party. */
    public Long getChargedPartyId() {
        if (member != null && member.getParty() != null) {
            return member.getParty().getId();
        }
        return party == null ? null : party.getId();
    }

    public ClubEvent getEvent() { return event; }
    public void setEvent(ClubEvent event) { this.event = event; }
    public MemberRef getMember() { return member; }
    public void setMember(MemberRef member) { this.member = member; }
    public PartyRef getParty() { return party; }
    public void setParty(PartyRef party) { this.party = party; }
    public Integer getAttendees() { return attendees; }
    public void setAttendees(Integer attendees) { this.attendees = attendees; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

package com.rollingstone.turfclub.hospitality.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * hospitality.reservation - a table booking. Start / end are venue local time (like race times). A table can hold one
 * HELD / CONFIRMED / SEATED reservation at a time (trg_reservation_guard_*). party_size SMALLINT UNSIGNED (Short).
 */
@Entity
@Table(name = "reservation", catalog = "hospitality")
public class Reservation extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outlet_id", nullable = false, updatable = false)
    private Outlet outlet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "table_id")
    private DiningTable table;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private MemberRef member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "guest_party_id")
    private PartyRef guest;

    @Column(name = "reservation_start", nullable = false)
    private LocalDateTime reservationStart;

    @Column(name = "reservation_end", nullable = false)
    private LocalDateTime reservationEnd;

    @Column(name = "party_size", nullable = false)
    private Short partySize;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = ReservationStatus.HELD.name();

    public boolean is(ReservationStatus s) {
        return s.name().equals(status);
    }

    /** Member label, else guest name. */
    public String getBookedFor() {
        if (member != null) {
            return member.getLabel();
        }
        return guest == null ? "" : guest.getDisplayName();
    }

    public Outlet getOutlet() { return outlet; }
    public void setOutlet(Outlet outlet) { this.outlet = outlet; }
    public DiningTable getTable() { return table; }
    public void setTable(DiningTable table) { this.table = table; }
    public MemberRef getMember() { return member; }
    public void setMember(MemberRef member) { this.member = member; }
    public PartyRef getGuest() { return guest; }
    public void setGuest(PartyRef guest) { this.guest = guest; }
    public LocalDateTime getReservationStart() { return reservationStart; }
    public void setReservationStart(LocalDateTime reservationStart) { this.reservationStart = reservationStart; }
    public LocalDateTime getReservationEnd() { return reservationEnd; }
    public void setReservationEnd(LocalDateTime reservationEnd) { this.reservationEnd = reservationEnd; }
    public Short getPartySize() { return partySize; }
    public void setPartySize(Short partySize) { this.partySize = partySize; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

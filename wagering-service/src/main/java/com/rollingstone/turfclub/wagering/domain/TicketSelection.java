package com.rollingstone.turfclub.wagering.domain;

import com.rollingstone.turfclub.common.lookup.RaceEntryRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * wagering.ticket_selection - one runner of a ticket. leg_no is always 1 (single-race bets);
 * selection_order is the finishing order picked (1st, 2nd, 3rd). SMALLINT UNSIGNED columns map to Short.
 */
@Entity
@Table(name = "ticket_selection", catalog = "wagering")
public class TicketSelection extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false, updatable = false)
    private WagerTicket ticket;

    @Column(name = "leg_no", nullable = false, updatable = false)
    private Short legNo;

    @Column(name = "selection_order", nullable = false, updatable = false)
    private Short selectionOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entry_id", nullable = false, updatable = false)
    private RaceEntryRef entry;

    public WagerTicket getTicket() { return ticket; }
    public void setTicket(WagerTicket ticket) { this.ticket = ticket; }
    public Short getLegNo() { return legNo; }
    public void setLegNo(Short legNo) { this.legNo = legNo; }
    public Short getSelectionOrder() { return selectionOrder; }
    public void setSelectionOrder(Short selectionOrder) { this.selectionOrder = selectionOrder; }
    public RaceEntryRef getEntry() { return entry; }
    public void setEntry(RaceEntryRef entry) { this.entry = entry; }
}

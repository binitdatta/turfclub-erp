package com.rollingstone.turfclub.hospitality.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/** hospitality.pos_order - a bill. ordered_at is venue local time; lines change only while OPEN (trigger). */
@Entity
@Table(name = "pos_order", catalog = "hospitality")
public class PosOrder extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outlet_id", nullable = false, updatable = false)
    private Outlet outlet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reservation_id")
    private Reservation reservation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private MemberRef member;

    @Column(name = "order_number", nullable = false, length = 70, updatable = false)
    private String orderNumber;

    @Column(name = "ordered_at", nullable = false, updatable = false)
    private LocalDateTime orderedAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = OrderStatus.OPEN.name();

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @OneToMany(mappedBy = "order")
    @OrderBy("id")
    private List<PosOrderLine> lines = new ArrayList<>();

    public boolean is(OrderStatus s) {
        return s.name().equals(status);
    }

    public BigDecimal getNetTotal() {
        return lines.stream().map(PosOrderLine::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTaxTotal() {
        return lines.stream().map(PosOrderLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getGrandTotal() {
        return lines.stream().map(PosOrderLine::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public Outlet getOutlet() { return outlet; }
    public void setOutlet(Outlet outlet) { this.outlet = outlet; }
    public Reservation getReservation() { return reservation; }
    public void setReservation(Reservation reservation) { this.reservation = reservation; }
    public MemberRef getMember() { return member; }
    public void setMember(MemberRef member) { this.member = member; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public LocalDateTime getOrderedAt() { return orderedAt; }
    public void setOrderedAt(LocalDateTime orderedAt) { this.orderedAt = orderedAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public List<PosOrderLine> getLines() { return lines; }
}

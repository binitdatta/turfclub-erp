package com.rollingstone.turfclub.hospitality.domain;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** hospitality.dining_table - seat_count SMALLINT UNSIGNED (Short); an inactive table takes no reservations. */
@Entity
@Table(name = "dining_table", catalog = "hospitality")
public class DiningTable extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outlet_id", nullable = false, updatable = false)
    private Outlet outlet;

    @Column(name = "table_code", nullable = false, length = 30)
    private String tableCode;

    @Column(name = "seat_count", nullable = false)
    private Short seatCount;

    @Column(name = "active", nullable = false)
    private Boolean active = Boolean.TRUE;

    /** "T3 (4 seats)" */
    public String getLabel() {
        return tableCode + " (" + seatCount + " seats)";
    }

    public Outlet getOutlet() { return outlet; }
    public void setOutlet(Outlet outlet) { this.outlet = outlet; }
    public String getTableCode() { return tableCode; }
    public void setTableCode(String tableCode) { this.tableCode = tableCode; }
    public Short getSeatCount() { return seatCount; }
    public void setSeatCount(Short seatCount) { this.seatCount = seatCount; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}

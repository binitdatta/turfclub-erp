package com.rollingstone.turfclub.hospitality.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** hospitality.outlet - restaurant, bar, banquet room or event space at a venue; capacity INT UNSIGNED (Integer). */
@Entity
@Table(name = "outlet", catalog = "hospitality")
public class Outlet extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false, updatable = false)
    private VenueRef venue;

    @Column(name = "code", nullable = false, length = 30, updatable = false)
    private String code;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "outlet_type", nullable = false)
    private String outletType;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    /** "GRILL - Paddock Grill" */
    public String getLabel() {
        return code + " - " + name;
    }

    public VenueRef getVenue() { return venue; }
    public void setVenue(VenueRef venue) { this.venue = venue; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getOutletType() { return outletType; }
    public void setOutletType(String outletType) { this.outletType = outletType; }
    public Integer getCapacity() { return capacity; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }
}

package com.rollingstone.turfclub.inventory.domain;

import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** inventory.stock_location - a store room, barn, kitchen or cellar at a venue (its legal entity owns the stock). */
@Entity
@Table(name = "stock_location", catalog = "inventory")
public class StockLocation extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false, updatable = false)
    private VenueRef venue;

    @Column(name = "code", nullable = false, length = 40, updatable = false)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    public String getLabel() {
        return code + " - " + name;
    }

    public VenueRef getVenue() { return venue; }
    public void setVenue(VenueRef venue) { this.venue = venue; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}

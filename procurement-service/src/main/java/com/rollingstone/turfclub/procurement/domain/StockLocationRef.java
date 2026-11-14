package com.rollingstone.turfclub.procurement.domain;

import org.hibernate.annotations.Immutable;

import com.rollingstone.turfclub.common.lookup.VenueRef;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of inventory.stock_location (owned by inventory-service): where goods are received. */
@Entity(name = "StockLocationRef")
@Immutable
@Table(name = "stock_location", catalog = "inventory")
public class StockLocationRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id")
    private VenueRef venue;

    @Column(name = "code")
    private String code;

    @Column(name = "name")
    private String name;

    protected StockLocationRef() {
    }

    public String getLabel() {
        return code + " - " + name;
    }

    public Long getId() { return id; }
    public VenueRef getVenue() { return venue; }
    public String getCode() { return code; }
    public String getName() { return name; }
}

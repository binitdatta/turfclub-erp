package com.rollingstone.turfclub.common.lookup;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only view of enterprise_core.venue for dropdowns in every module. */
@Entity(name = "VenueRef")
@Immutable
@Table(name = "venue", catalog = "enterprise_core")
public class VenueRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "code")
    private String code;

    @Column(name = "name")
    private String name;

    @Column(name = "timezone_name")
    private String timezoneName;

    protected VenueRef() {
    }

    public Long getId() {
        return id;
    }

    public Long getEntityId() {
        return entityId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getTimezoneName() {
        return timezoneName;
    }

    public String getLabel() {
        return code + " - " + name;
    }

    /** Current wall-clock time at the venue (race times are venue local time); UTC if the zone is unknown. */
    public LocalDateTime localNow() {
        try {
            return LocalDateTime.now(ZoneId.of(timezoneName == null ? "UTC" : timezoneName));
        } catch (RuntimeException ex) {
            return LocalDateTime.now(ZoneId.of("UTC"));
        }
    }
}

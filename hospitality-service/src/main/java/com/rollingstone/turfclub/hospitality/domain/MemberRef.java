package com.rollingstone.turfclub.hospitality.domain;

import java.time.LocalDate;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Read-only view of membership.club_member (owned by membership-service) for pickers and grids. Whether a member may
 * book or charge is asked from membership-service's standing API, not decided from this row.
 */
@Entity(name = "MemberRef")
@Immutable
@Table(name = "club_member", catalog = "membership")
public class MemberRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id")
    private PartyRef party;

    @Column(name = "member_number")
    private String memberNumber;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected MemberRef() {
    }

    /** "MBR-2026-000001 Evelyn Hart" */
    public String getLabel() {
        return memberNumber + (party == null ? "" : " " + party.getDisplayName());
    }

    public Long getId() { return id; }
    public PartyRef getParty() { return party; }
    public String getMemberNumber() { return memberNumber; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public String getStatus() { return status; }
}

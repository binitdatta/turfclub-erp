package com.rollingstone.turfclub.membership.domain;

import java.time.LocalDate;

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

/** membership.club_member - one membership per party; party and member number never change (trg_club_member_guard_upd). */
@Entity
@Table(name = "club_member", catalog = "membership")
public class ClubMember extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private PartyRef party;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private MembershipPlan plan;

    @Column(name = "member_number", nullable = false, length = 50, updatable = false)
    private String memberNumber;

    @Column(name = "joined_on", nullable = false)
    private LocalDate joinedOn;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = MemberStatus.APPLIED.name();

    public boolean is(MemberStatus s) {
        return s.name().equals(status);
    }

    /** ACTIVE and not past its expiry date on the given day. */
    public boolean isInGoodStanding(LocalDate day) {
        return is(MemberStatus.ACTIVE) && (expiresOn == null || !expiresOn.isBefore(day));
    }

    /** "MBR-2026-000001 Evelyn Hart" */
    public String getLabel() {
        return memberNumber + (party == null ? "" : " " + party.getDisplayName());
    }

    public PartyRef getParty() { return party; }
    public void setParty(PartyRef party) { this.party = party; }
    public MembershipPlan getPlan() { return plan; }
    public void setPlan(MembershipPlan plan) { this.plan = plan; }
    public String getMemberNumber() { return memberNumber; }
    public void setMemberNumber(String memberNumber) { this.memberNumber = memberNumber; }
    public LocalDate getJoinedOn() { return joinedOn; }
    public void setJoinedOn(LocalDate joinedOn) { this.joinedOn = joinedOn; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate expiresOn) { this.expiresOn = expiresOn; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

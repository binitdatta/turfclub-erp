package com.rollingstone.turfclub.membership.domain;

import java.time.LocalDate;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** membership.member_dependent - family member using the club on the member's account; access_until null = open-ended. */
@Entity
@Table(name = "member_dependent", catalog = "membership")
public class MemberDependent extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false, updatable = false)
    private ClubMember member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dependent_party_id", nullable = false, updatable = false)
    private PartyRef dependent;

    @Column(name = "relationship", nullable = false, length = 40)
    private String relationship;

    @Column(name = "access_until")
    private LocalDate accessUntil;

    public boolean hasAccess(LocalDate day) {
        return accessUntil == null || !accessUntil.isBefore(day);
    }

    public ClubMember getMember() { return member; }
    public void setMember(ClubMember member) { this.member = member; }
    public PartyRef getDependent() { return dependent; }
    public void setDependent(PartyRef dependent) { this.dependent = dependent; }
    public String getRelationship() { return relationship; }
    public void setRelationship(String relationship) { this.relationship = relationship; }
    public LocalDate getAccessUntil() { return accessUntil; }
    public void setAccessUntil(LocalDate accessUntil) { this.accessUntil = accessUntil; }
}

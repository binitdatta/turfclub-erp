package com.rollingstone.turfclub.racing.domain;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** racing_operations.race_official - steward, starter, judge ... (role from RACE_OFFICIAL_ROLE). */
@Entity
@Table(name = "race_official", catalog = "racing_operations")
public class RaceOfficial extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "race_id", nullable = false, updatable = false)
    private Race race;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "official_party_id", nullable = false, updatable = false)
    private PartyRef official;

    @Column(name = "role_code", nullable = false, length = 50)
    private String roleCode;

    public Race getRace() { return race; }
    public void setRace(Race race) { this.race = race; }
    public PartyRef getOfficial() { return official; }
    public void setOfficial(PartyRef official) { this.official = official; }
    public String getRoleCode() { return roleCode; }
    public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
}

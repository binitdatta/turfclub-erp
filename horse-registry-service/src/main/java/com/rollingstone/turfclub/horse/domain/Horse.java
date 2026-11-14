package com.rollingstone.turfclub.horse.domain;

import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * horse_registry.horse. Pedigree rules (sire is an entire male, dam is female, both foaled before
 * the horse, no cycles) are checked in HorseService; self-sire / sire = dam are also guarded by the
 * trg_horse_pedigree_guard triggers (21_turfclub_extensions.sql).
 */
@Entity
@Table(name = "horse", catalog = "horse_registry")
public class Horse extends AuditableEntity {

    @Column(name = "registration_no", nullable = false, length = 50)
    private String registrationNo;

    @Column(name = "registered_name", nullable = false, length = 160)
    private String registeredName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sex", nullable = false)
    private String sex;

    @Column(name = "breed", nullable = false, length = 80)
    private String breed;

    @Column(name = "color", length = 50)
    private String color;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sire_id")
    private Horse sire;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dam_id")
    private Horse dam;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country_of_birth", length = 2)
    private String countryOfBirth;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = HorseStatus.PENDING.name();

    public HorseStatus statusEnum() {
        return HorseStatus.valueOf(status);
    }

    public HorseSex sexEnum() {
        return HorseSex.of(sex);
    }

    public boolean isActive() {
        return HorseStatus.ACTIVE.name().equals(status);
    }

    /** "Thunder Road (RSTC-H-0003)" */
    public String getLabel() {
        return registeredName + " (" + registrationNo + ")";
    }

    public String getRegistrationNo() { return registrationNo; }
    public void setRegistrationNo(String registrationNo) { this.registrationNo = registrationNo; }
    public String getRegisteredName() { return registeredName; }
    public void setRegisteredName(String registeredName) { this.registeredName = registeredName; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }
    public String getSex() { return sex; }
    public void setSex(String sex) { this.sex = sex; }
    public String getBreed() { return breed; }
    public void setBreed(String breed) { this.breed = breed; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public Horse getSire() { return sire; }
    public void setSire(Horse sire) { this.sire = sire; }
    public Horse getDam() { return dam; }
    public void setDam(Horse dam) { this.dam = dam; }
    public String getCountryOfBirth() { return countryOfBirth; }
    public void setCountryOfBirth(String countryOfBirth) { this.countryOfBirth = countryOfBirth; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

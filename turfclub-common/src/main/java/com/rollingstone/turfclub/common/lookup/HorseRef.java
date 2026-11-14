package com.rollingstone.turfclub.common.lookup;

import java.time.LocalDate;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Read-only view of horse_registry.horse for pickers in every module (trainer assignments,
 * race entries, prize awards ...). Only horse-registry-service writes horses.
 */
@Entity(name = "HorseRef")
@Immutable
@Table(name = "horse", catalog = "horse_registry")
public class HorseRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "registration_no")
    private String registrationNo;

    @Column(name = "registered_name")
    private String registeredName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sex")
    private String sex;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected HorseRef() {
    }

    public Long getId() {
        return id;
    }

    public String getRegistrationNo() {
        return registrationNo;
    }

    public String getRegisteredName() {
        return registeredName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public String getSex() {
        return sex;
    }

    public String getStatus() {
        return status;
    }

    /** "Thunder Road (RSTC-H-0003)" */
    public String getLabel() {
        return registeredName + " (" + registrationNo + ")";
    }
}

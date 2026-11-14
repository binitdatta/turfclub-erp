package com.rollingstone.turfclub.common.lookup;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only view of enterprise_core.legal_entity for dropdowns in every module. */
@Entity(name = "LegalEntityRef")
@Immutable
@Table(name = "legal_entity", catalog = "enterprise_core")
public class LegalEntityRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "code")
    private String code;

    @Column(name = "name")
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "base_currency")
    private String baseCurrency;

    @Column(name = "active")
    private Boolean active;

    protected LegalEntityRef() {
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getBaseCurrency() {
        return baseCurrency;
    }

    public Boolean getActive() {
        return active;
    }

    public String getLabel() {
        return code + " - " + name;
    }
}

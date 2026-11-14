package com.rollingstone.turfclub.common.refdata;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** reference_data.ref_domain - a named list of key/value pairs owned by one module. */
@Entity
@Table(name = "ref_domain", catalog = "reference_data")
public class RefDomain extends AuditableEntity {

    @Column(name = "module_code", nullable = false, length = 40)
    private String moduleCode;

    @Column(name = "domain_code", nullable = false, length = 60)
    private String domainCode;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 250)
    private String description;

    @Column(name = "system_managed", nullable = false)
    private Boolean systemManaged = Boolean.FALSE;

    public String getModuleCode() {
        return moduleCode;
    }

    public void setModuleCode(String moduleCode) {
        this.moduleCode = moduleCode;
    }

    public String getDomainCode() {
        return domainCode;
    }

    public void setDomainCode(String domainCode) {
        this.domainCode = domainCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Boolean getSystemManaged() {
        return systemManaged;
    }

    public void setSystemManaged(Boolean systemManaged) {
        this.systemManaged = systemManaged;
    }
}

package com.rollingstone.turfclub.common.refdata;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class RefDomainForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 40)
    private String moduleCode;

    @NotBlank
    @Size(max = 60)
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "Use UPPER_SNAKE_CASE (letters, digits, underscore)")
    private String domainCode;

    @NotBlank
    @Size(max = 120)
    private String name;

    @Size(max = 250)
    private String description;

    public static RefDomainForm from(RefDomain domain) {
        RefDomainForm form = new RefDomainForm();
        form.id = domain.getId();
        form.versionNo = domain.getVersionNo();
        form.moduleCode = domain.getModuleCode();
        form.domainCode = domain.getDomainCode();
        form.name = domain.getName();
        form.description = domain.getDescription();
        return form;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(Long versionNo) {
        this.versionNo = versionNo;
    }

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
        this.domainCode = domainCode == null ? null : domainCode.trim().toUpperCase(java.util.Locale.ROOT);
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
}

package com.rollingstone.turfclub.core.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Shared form for app_role and permission maintenance. */
public class CodeDescriptionForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 90)
    @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_.:-]*$", message = "Letters, digits, '.', '_', ':' or '-'")
    private String code;

    @Size(max = 250)
    private String description;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}

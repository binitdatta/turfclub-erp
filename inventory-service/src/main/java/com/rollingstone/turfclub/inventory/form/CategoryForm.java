package com.rollingstone.turfclub.inventory.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class CategoryForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 40)
    @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]*$", message = "Letters, digits and _ (e.g. FNB_FOOD)")
    private String code;

    @NotBlank
    @Size(max = 120)
    private String name;

    @NotBlank(message = "Select the GL class")
    private String glClass = "STORES";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getGlClass() { return glClass; }
    public void setGlClass(String glClass) { this.glClass = glClass; }
}

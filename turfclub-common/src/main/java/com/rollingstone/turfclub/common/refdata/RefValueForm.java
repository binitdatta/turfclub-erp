package com.rollingstone.turfclub.common.refdata;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class RefValueForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 60)
    private String valueKey;

    @NotBlank
    @Size(max = 160)
    private String valueLabel;

    @NotNull
    private Integer sortOrder = 0;

    private boolean active = true;

    public static RefValueForm from(RefValue value) {
        RefValueForm form = new RefValueForm();
        form.id = value.getId();
        form.versionNo = value.getVersionNo();
        form.valueKey = value.getValueKey();
        form.valueLabel = value.getValueLabel();
        form.sortOrder = value.getSortOrder();
        form.active = Boolean.TRUE.equals(value.getActive());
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

    public String getValueKey() {
        return valueKey;
    }

    public void setValueKey(String valueKey) {
        this.valueKey = valueKey;
    }

    public String getValueLabel() {
        return valueLabel;
    }

    public void setValueLabel(String valueLabel) {
        this.valueLabel = valueLabel;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}

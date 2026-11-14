package com.rollingstone.turfclub.gl.form;

import java.util.Locale;

import com.rollingstone.turfclub.gl.domain.AccountType;
import com.rollingstone.turfclub.gl.domain.GlAccount;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class AccountForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 40)
    @Pattern(regexp = "^[A-Z0-9][A-Z0-9._-]*$", message = "Digits, upper-case letters, '.', '-' or '_'")
    private String accountCode;

    @NotBlank
    @Size(max = 160)
    private String name;

    @NotNull
    private AccountType accountType = AccountType.EXPENSE;

    private Long parentId;
    private boolean allowPosting = true;
    private boolean active = true;

    public static AccountForm from(GlAccount a) {
        AccountForm f = new AccountForm();
        f.id = a.getId();
        f.versionNo = a.getVersionNo();
        f.entityId = a.getEntity().getId();
        f.accountCode = a.getAccountCode();
        f.name = a.getName();
        f.accountType = AccountType.valueOf(a.getAccountType());
        f.parentId = a.getParent() == null ? null : a.getParent().getId();
        f.allowPosting = Boolean.TRUE.equals(a.getAllowPosting());
        f.active = Boolean.TRUE.equals(a.getActive());
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String accountCode) { this.accountCode = accountCode == null ? null : accountCode.toUpperCase(Locale.ROOT); }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public AccountType getAccountType() { return accountType; }
    public void setAccountType(AccountType accountType) { this.accountType = accountType; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public boolean isAllowPosting() { return allowPosting; }
    public void setAllowPosting(boolean allowPosting) { this.allowPosting = allowPosting; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}

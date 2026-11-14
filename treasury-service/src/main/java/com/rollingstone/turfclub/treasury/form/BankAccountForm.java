package com.rollingstone.turfclub.treasury.form;

import com.rollingstone.turfclub.treasury.domain.BankAccount;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class BankAccountForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 160)
    private String bankName;

    @NotBlank
    @Size(max = 32)
    @Pattern(regexp = "^[*#0-9 -]+$", message = "Masked number only, e.g. ****4821 - never the full account number")
    private String accountMask;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "Three-letter ISO code, e.g. USD")
    private String currency = "USD";

    @NotNull(message = "Select the GL cash account")
    private Long glAccountId;

    @NotBlank
    private String status = BankAccount.ACTIVE;

    public static BankAccountForm from(BankAccount b) {
        BankAccountForm f = new BankAccountForm();
        f.id = b.getId();
        f.versionNo = b.getVersionNo();
        f.bankName = b.getBankName();
        f.accountMask = b.getAccountMask();
        f.currency = b.getCurrency();
        f.glAccountId = b.getGlAccount().getId();
        f.status = b.getStatus();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName; }
    public String getAccountMask() { return accountMask; }
    public void setAccountMask(String accountMask) { this.accountMask = accountMask; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Long getGlAccountId() { return glAccountId; }
    public void setGlAccountId(Long glAccountId) { this.glAccountId = glAccountId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

package com.rollingstone.turfclub.gl.form;

import java.util.Locale;
import java.util.Objects;

import com.rollingstone.turfclub.gl.domain.PostingRule;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class PostingRuleForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotBlank
    @Size(max = 50)
    private String sourceModule;

    @NotBlank
    @Size(max = 80)
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "UPPER_SNAKE_CASE, e.g. GOODS_RECEIVED")
    private String eventCode;

    @NotNull(message = "Select the debit account")
    private Long debitAccountId;

    @NotNull(message = "Select the credit account")
    private Long creditAccountId;

    private boolean active = true;

    @AssertTrue(message = "Debit and credit accounts must be different")
    public boolean isAccountsDifferent() {
        return debitAccountId == null || creditAccountId == null || !Objects.equals(debitAccountId, creditAccountId);
    }

    public static PostingRuleForm from(PostingRule r) {
        PostingRuleForm f = new PostingRuleForm();
        f.id = r.getId();
        f.versionNo = r.getVersionNo();
        f.entityId = r.getEntity().getId();
        f.sourceModule = r.getSourceModule();
        f.eventCode = r.getEventCode();
        f.debitAccountId = r.getDebitAccount().getId();
        f.creditAccountId = r.getCreditAccount().getId();
        f.active = Boolean.TRUE.equals(r.getActive());
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public String getSourceModule() { return sourceModule; }
    public void setSourceModule(String sourceModule) { this.sourceModule = sourceModule; }
    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode == null ? null : eventCode.toUpperCase(Locale.ROOT); }
    public Long getDebitAccountId() { return debitAccountId; }
    public void setDebitAccountId(Long debitAccountId) { this.debitAccountId = debitAccountId; }
    public Long getCreditAccountId() { return creditAccountId; }
    public void setCreditAccountId(Long creditAccountId) { this.creditAccountId = creditAccountId; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}

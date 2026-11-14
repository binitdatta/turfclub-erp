package com.rollingstone.turfclub.gl.form;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.gl.domain.Journal;
import com.rollingstone.turfclub.gl.domain.JournalLine;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Manual journal entry (source module GL). Lines are bound as lines[0].accountId, lines[0].debit ... */
public class JournalForm {

    public static final int MIN_ROWS = 4;

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the legal entity")
    private Long entityId;

    @NotNull
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate journalDate = LocalDate.now();

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "ISO 4217 code, e.g. USD")
    private String currency = "USD";

    @NotBlank(message = "Give the journal a reference, e.g. ACCRUAL-OCT-UTILITIES")
    @Size(max = 100)
    private String reference;

    private List<JournalLineForm> lines = new ArrayList<>();

    public static JournalForm blank(Long entityId, String currency) {
        JournalForm f = new JournalForm();
        f.entityId = entityId;
        if (currency != null) {
            f.currency = currency;
        }
        f.padRows();
        return f;
    }

    public static JournalForm from(Journal j) {
        JournalForm f = new JournalForm();
        f.id = j.getId();
        f.versionNo = j.getVersionNo();
        f.entityId = j.getEntity().getId();
        f.journalDate = j.getJournalDate();
        f.currency = j.getCurrency();
        f.reference = j.getSourceReference();
        for (JournalLine line : j.getLines()) {
            f.lines.add(JournalLineForm.from(line));
        }
        f.padRows();
        return f;
    }

    /** Non-blank lines only. */
    public List<JournalLineForm> filledLines() {
        return lines.stream().filter(l -> l != null && !l.isBlank()).toList();
    }

    /** Ensures the grid always shows at least MIN_ROWS rows plus one spare. */
    public void padRows() {
        lines.removeIf(l -> l == null);
        int wanted = Math.max(MIN_ROWS, filledLines().size() + 1);
        while (lines.size() < wanted) {
            lines.add(new JournalLineForm());
        }
    }

    public BigDecimal getTotalDebit() {
        return filledLines().stream().map(JournalLineForm::debitOrZero).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotalCredit() {
        return filledLines().stream().map(JournalLineForm::creditOrZero).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public boolean isBalanced() {
        return getTotalDebit().compareTo(getTotalCredit()) == 0 && getTotalDebit().signum() > 0;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public LocalDate getJournalDate() { return journalDate; }
    public void setJournalDate(LocalDate journalDate) { this.journalDate = journalDate; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public List<JournalLineForm> getLines() { return lines; }
    public void setLines(List<JournalLineForm> lines) { this.lines = lines; }
}

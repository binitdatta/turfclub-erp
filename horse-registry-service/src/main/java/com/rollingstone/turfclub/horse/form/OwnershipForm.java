package com.rollingstone.turfclub.horse.form;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/**
 * A complete ownership structure effective from one date. Blank rows (no owner and no share)
 * are ignored, so the screen can offer a few empty rows.
 */
public class OwnershipForm {

    public static final BigDecimal HUNDRED = new BigDecimal("100");

    private Long horseVersionNo;

    @NotNull(message = "Enter the date the structure takes effect")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveFrom;

    @Valid
    private List<OwnershipRowForm> rows = new ArrayList<>();

    /** Rows with an owner or a share entered. */
    public List<OwnershipRowForm> filledRows() {
        return rows.stream().filter(r -> !r.isBlank()).toList();
    }

    public BigDecimal getTotal() {
        return filledRows().stream()
                .map(OwnershipRowForm::getOwnershipPct)
                .filter(p -> p != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @AssertTrue(message = "Enter at least one owner")
    public boolean isHasOwners() {
        return !filledRows().isEmpty();
    }

    @AssertTrue(message = "Every filled row needs an owner and a share")
    public boolean isRowsComplete() {
        return filledRows().stream().allMatch(r -> r.getOwnerPartyId() != null && r.getOwnershipPct() != null);
    }

    @AssertTrue(message = "An owner can appear only once in a structure")
    public boolean isOwnersUnique() {
        Set<Long> seen = new HashSet<>();
        for (OwnershipRowForm row : filledRows()) {
            if (row.getOwnerPartyId() != null && !seen.add(row.getOwnerPartyId())) {
                return false;
            }
        }
        return true;
    }

    @AssertTrue(message = "Shares must total exactly 100 %")
    public boolean isTotalHundred() {
        return filledRows().isEmpty() || getTotal().compareTo(HUNDRED) == 0;
    }

    /** Pads the list to at least {@code size} rows for the entry screen. */
    public OwnershipForm padTo(int size) {
        while (rows.size() < size) {
            rows.add(new OwnershipRowForm());
        }
        return this;
    }

    public Long getHorseVersionNo() { return horseVersionNo; }
    public void setHorseVersionNo(Long horseVersionNo) { this.horseVersionNo = horseVersionNo; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public List<OwnershipRowForm> getRows() { return rows; }
    public void setRows(List<OwnershipRowForm> rows) { this.rows = rows; }
}

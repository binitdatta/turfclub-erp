package com.rollingstone.turfclub.common.integration;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Contract of POST /api/v1/accounting-events on finance-gl-service.
 * (entityId, sourceModule, sourceReference) is the idempotency key: sending the same event twice
 * returns the journal created the first time.
 * debitAccountCode / creditAccountCode (Stage 8, optional) replace the posting rule's account on that side - AP posts
 * each invoice line to its own expense account, AR to its revenue account, treasury to the bank's GL account. The GL
 * accepts only active posting accounts of the same entity.
 */
public record AccountingEventRequest(
        @Size(max = 36) String eventUuid,
        @NotNull Long entityId,
        @NotBlank @Size(max = 50) String sourceModule,
        @NotBlank @Size(max = 80) String eventCode,
        @NotBlank @Size(max = 100) String sourceReference,
        @NotNull LocalDate eventDate,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull @DecimalMin(value = "0.0001") @Digits(integer = 15, fraction = 4) BigDecimal amount,
        Long partyId,
        @Size(max = 255) String description,
        @Size(max = 40) String debitAccountCode,
        @Size(max = 40) String creditAccountCode) {

    /** Event without account overrides (Stages 2-7). */
    public AccountingEventRequest(String eventUuid, Long entityId, String sourceModule, String eventCode, String sourceReference,
                                  LocalDate eventDate, String currency, BigDecimal amount, Long partyId, String description) {
        this(eventUuid, entityId, sourceModule, eventCode, sourceReference, eventDate, currency, amount, partyId, description, null, null);
    }
}

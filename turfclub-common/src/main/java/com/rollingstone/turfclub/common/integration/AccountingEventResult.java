package com.rollingstone.turfclub.common.integration;

/** Response of POST /api/v1/accounting-events. duplicate = true when the event had been posted before. */
public record AccountingEventResult(Long journalId, String journalNo, String status, boolean duplicate) {
}

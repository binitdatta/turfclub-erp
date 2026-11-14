package com.rollingstone.turfclub.membership.domain;

/** membership.membership_renewal.status: DUE --invoice--> INVOICED --paid--> PAID; DUE --waive--> WAIVED. */
public enum RenewalStatus {
    DUE, INVOICED, PAID, WAIVED
}

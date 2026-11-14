package com.rollingstone.turfclub.membership.domain;

/**
 * membership.club_member.status
 * <pre>
 *   APPLIED --activate (first year invoiced)--> ACTIVE
 *   ACTIVE <--suspend / reinstate--> SUSPENDED
 *   ACTIVE --expiry job (expires_on passed)--> EXPIRED --renewal invoiced / waived--> ACTIVE
 *   APPLIED / ACTIVE / SUSPENDED / EXPIRED --cancel--> CANCELLED (final)
 * </pre>
 */
public enum MemberStatus {
    APPLIED, ACTIVE, SUSPENDED, EXPIRED, CANCELLED
}

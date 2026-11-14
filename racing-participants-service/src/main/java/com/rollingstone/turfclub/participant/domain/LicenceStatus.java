package com.rollingstone.turfclub.participant.domain;

/**
 * racing_participants.participant_license.status
 * <pre>
 *   ACTIVE <--suspend / reinstate--> SUSPENDED
 *     |  \                              |
 *     |   +------- revoke --------------+--> REVOKED (terminal)
 *     +-- valid_to passed (nightly job) ------> EXPIRED (terminal; renew = new licence)
 * </pre>
 */
public enum LicenceStatus {
    ACTIVE, SUSPENDED, EXPIRED, REVOKED
}

package com.rollingstone.turfclub.wagering.domain;

/**
 * wagering.betting_pool.status
 * <pre>
 *   OPEN <--suspend / resume--> SUSPENDED
 *   OPEN / SUSPENDED --close (race start, automatic)--> CLOSED --settle (official result)--> SETTLED
 *   OPEN / SUSPENDED / CLOSED --void (race cancelled, manual)--> VOID (every ticket refunded)
 * </pre>
 */
public enum PoolStatus {
    OPEN, SUSPENDED, CLOSED, SETTLED, VOID
}

package com.rollingstone.turfclub.hospitality.domain;

/**
 * How a POS order is settled. CASH and CARD post POS_SALE / POS_SALES_TAX (Dr cash on hand); MEMBER_ACCOUNT posts
 * POS_MEMBER_CHARGE / POS_MEMBER_TAX (Dr AR - members) and needs a member in good standing.
 */
public enum Tender {
    CASH, CARD, MEMBER_ACCOUNT
}

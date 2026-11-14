package com.rollingstone.turfclub.prizes.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * prizes_settlement.ticket_payout - payment of a WON ticket at the window (one per ticket).
 * paid_amount = gross_amount - tax_withheld (CHECK); paid_at is UTC; payment_reference PAY-yyyy-nnnnnn.
 */
@Entity
@Table(name = "ticket_payout", catalog = "prizes_settlement")
public class TicketPayout extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false, updatable = false)
    private WagerTicketRef ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "beneficiary_party_id")
    private PartyRef beneficiary;

    @Column(name = "gross_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "tax_withheld", nullable = false, precision = 18, scale = 2)
    private BigDecimal taxWithheld = BigDecimal.ZERO;

    @Column(name = "paid_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal paidAmount;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "payment_reference", length = 100)
    private String paymentReference;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = PayoutStatus.PENDING.name();

    public boolean is(PayoutStatus s) {
        return s.name().equals(status);
    }

    public WagerTicketRef getTicket() { return ticket; }
    public void setTicket(WagerTicketRef ticket) { this.ticket = ticket; }
    public PartyRef getBeneficiary() { return beneficiary; }
    public void setBeneficiary(PartyRef beneficiary) { this.beneficiary = beneficiary; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public void setGrossAmount(BigDecimal grossAmount) { this.grossAmount = grossAmount; }
    public BigDecimal getTaxWithheld() { return taxWithheld; }
    public void setTaxWithheld(BigDecimal taxWithheld) { this.taxWithheld = taxWithheld; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String paymentReference) { this.paymentReference = paymentReference; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

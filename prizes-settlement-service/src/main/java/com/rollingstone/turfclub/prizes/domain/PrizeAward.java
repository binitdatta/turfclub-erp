package com.rollingstone.turfclub.prizes.domain;

import java.math.BigDecimal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.lookup.RaceResultRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * prizes_settlement.prize_award - one beneficiary's share of a placed horse's prize money
 * (owners by ownership share, jockey and trainer by percentage). net = gross - withholding (CHECK).
 */
@Entity
@Table(name = "prize_award", catalog = "prizes_settlement")
public class PrizeAward extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "result_id", nullable = false, updatable = false)
    private RaceResultRef result;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "beneficiary_party_id", nullable = false, updatable = false)
    private PartyRef beneficiary;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "award_type", nullable = false, updatable = false)
    private String awardType;

    @Column(name = "gross_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "withholding_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal withholdingAmount = BigDecimal.ZERO;

    @Column(name = "net_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal netAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = AwardStatus.CALCULATED.name();

    public boolean is(AwardStatus s) {
        return s.name().equals(status);
    }

    public RaceResultRef getResult() { return result; }
    public void setResult(RaceResultRef result) { this.result = result; }
    public PartyRef getBeneficiary() { return beneficiary; }
    public void setBeneficiary(PartyRef beneficiary) { this.beneficiary = beneficiary; }
    public String getAwardType() { return awardType; }
    public void setAwardType(String awardType) { this.awardType = awardType; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public void setGrossAmount(BigDecimal grossAmount) { this.grossAmount = grossAmount; }
    public BigDecimal getWithholdingAmount() { return withholdingAmount; }
    public void setWithholdingAmount(BigDecimal withholdingAmount) { this.withholdingAmount = withholdingAmount; }
    public BigDecimal getNetAmount() { return netAmount; }
    public void setNetAmount(BigDecimal netAmount) { this.netAmount = netAmount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

package com.rollingstone.turfclub.procurement.domain;

import java.time.LocalDate;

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

/** procurement.purchase_requisition - DRAFT -> SUBMITTED -> APPROVED / REJECTED, APPROVED -> CLOSED when ordered. */
@Entity
@Table(name = "purchase_requisition", catalog = "procurement")
public class PurchaseRequisition extends AuditableEntity {

    @Column(name = "entity_id", nullable = false, updatable = false)
    private Long entityId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_party_id", nullable = false)
    private PartyRef requester;

    @Column(name = "requisition_no", nullable = false, updatable = false, length = 60)
    private String requisitionNo;

    @Column(name = "requested_on", nullable = false)
    private LocalDate requestedOn;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = RequisitionStatus.DRAFT.name();

    public boolean is(RequisitionStatus s) {
        return s.name().equals(status);
    }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public PartyRef getRequester() { return requester; }
    public void setRequester(PartyRef requester) { this.requester = requester; }
    public String getRequisitionNo() { return requisitionNo; }
    public void setRequisitionNo(String requisitionNo) { this.requisitionNo = requisitionNo; }
    public LocalDate getRequestedOn() { return requestedOn; }
    public void setRequestedOn(LocalDate requestedOn) { this.requestedOn = requestedOn; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}

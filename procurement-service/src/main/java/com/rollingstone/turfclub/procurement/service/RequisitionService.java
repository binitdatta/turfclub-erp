package com.rollingstone.turfclub.procurement.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.procurement.domain.InventoryItemRef;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;
import com.rollingstone.turfclub.procurement.domain.PurchaseRequisition;
import com.rollingstone.turfclub.procurement.domain.RequisitionLine;
import com.rollingstone.turfclub.procurement.domain.RequisitionStatus;
import com.rollingstone.turfclub.procurement.form.OrderForm;
import com.rollingstone.turfclub.procurement.form.RequisitionForm;
import com.rollingstone.turfclub.procurement.form.RequisitionLineForm;
import com.rollingstone.turfclub.procurement.integration.InventoryClient;
import com.rollingstone.turfclub.procurement.integration.InventoryClient.Reorder;
import com.rollingstone.turfclub.procurement.repository.RequisitionLineRepository;
import com.rollingstone.turfclub.procurement.repository.RequisitionRepository;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Purchase requisitions (REQ-YYYY-nnnnnn): DRAFT (lines change) -> SUBMITTED -> APPROVED / REJECTED (SUBMITTED can be
 * recalled to DRAFT); an APPROVED requisition is ordered from one supplier, which copies its lines into a DRAFT
 * purchase order and CLOSES it. "From the reorder report" fills the lines from inventory-service.
 */
@Service
@Transactional(readOnly = true)
public class RequisitionService {

    public static final String PREFIX = "REQ";

    public record RequisitionFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    /** POST /api/v1/requisitions: a requisition with its lines, submitted for approval in one transaction. */
    public record RequisitionRequest(@NotNull(message = "requesterPartyId is required") Long requesterPartyId,
                                     LocalDate requestedOn,
                                     @NotEmpty(message = "at least one line is required") @Size(max = 200) List<@Valid RequisitionLineForm> lines) {
    }

    private final RequisitionRepository repository;
    private final RequisitionLineRepository lineRepository;
    private final PurchaseOrderService orderService;
    private final CatalogRefService catalog;
    private final InventoryClient inventory;
    private final DocumentNumberService numbers;
    private final ProcurementSettings settings;
    private final EntityManager entityManager;

    public RequisitionService(RequisitionRepository repository, RequisitionLineRepository lineRepository,
                              PurchaseOrderService orderService, CatalogRefService catalog, InventoryClient inventory,
                              DocumentNumberService numbers, ProcurementSettings settings, EntityManager entityManager) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.orderService = orderService;
        this.catalog = catalog;
        this.inventory = inventory;
        this.numbers = numbers;
        this.settings = settings;
        this.entityManager = entityManager;
    }

    public Page<PurchaseRequisition> search(RequisitionFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<PurchaseRequisition> export(RequisitionFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public PurchaseRequisition get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Requisition " + id));
    }

    public List<RequisitionLine> lines(Long id) {
        return lineRepository.findByRequisition(id);
    }

    public BigDecimal estimatedTotal(List<RequisitionLine> lines) {
        return lines.stream().map(RequisitionLine::getEstimatedTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public long countStatus(RequisitionStatus status) {
        return repository.countStatus(status.name());
    }

    @Transactional
    public PurchaseRequisition create(RequisitionForm form) {
        PartyRef requester = entityManager.find(PartyRef.class, form.getRequesterPartyId());
        if (requester == null) {
            throw new IllegalArgumentException("Party " + form.getRequesterPartyId() + " does not exist.");
        }
        List<Reorder> reorder = form.isFromReorder() ? inventory.belowReorder().stream().filter(r -> r.suggested().signum() > 0).toList() : List.of();
        if (form.isFromReorder() && reorder.isEmpty()) {
            throw new IllegalStateException("Inventory reports no item at or below its reorder point - nothing to requisition.");
        }
        LocalDate on = form.getRequestedOn() != null ? form.getRequestedOn() : settings.clubNow().toLocalDate();
        Long entityId = settings.defaultEntityId();
        PurchaseRequisition r = new PurchaseRequisition();
        r.setEntityId(entityId);
        r.setRequester(requester);
        r.setRequestedOn(on);
        r.setRequisitionNo(numbers.next(entityId, PREFIX, on));
        r = repository.save(r);
        short no = 0;
        for (Reorder row : reorder) {
            InventoryItemRef item = catalog.activeItem(row.itemId());
            RequisitionLine l = new RequisitionLine();
            l.setRequisition(r);
            l.setLineNo(++no);
            l.setItem(item);
            l.setQuantity(row.suggested().setScale(3, RoundingMode.HALF_UP));
            l.setEstimatedUnitCost(item.getStandardCost().setScale(4, RoundingMode.HALF_UP));
            lineRepository.save(l);
        }
        return r;
    }

    /** Creates the requisition, adds every line and submits it (status SUBMITTED) - all or nothing. */
    @Transactional
    public PurchaseRequisition createSubmitted(RequisitionRequest request) {
        RequisitionForm form = new RequisitionForm();
        form.setRequesterPartyId(request.requesterPartyId());
        form.setRequestedOn(request.requestedOn());
        form.setFromReorder(false);
        PurchaseRequisition r = create(form);
        for (RequisitionLineForm line : request.lines()) {
            addLine(r.getId(), line);
        }
        entityManager.flush();
        return changeStatus(r.getId(), "SUBMIT", get(r.getId()).getVersionNo());
    }

    @Transactional
    public RequisitionLine addLine(Long id, RequisitionLineForm form) {
        PurchaseRequisition r = draft(id);
        InventoryItemRef item = catalog.activeItem(form.getItemId());
        RequisitionLine l = new RequisitionLine();
        l.setRequisition(r);
        l.setLineNo((short) (lineRepository.maxLineNo(id) + 1));
        l.setItem(item);
        l.setQuantity(form.getQuantity().setScale(3, RoundingMode.HALF_UP));
        BigDecimal cost = form.getEstimatedUnitCost() != null ? form.getEstimatedUnitCost() : item.getStandardCost();
        l.setEstimatedUnitCost(cost.setScale(4, RoundingMode.HALF_UP));
        l.setNeededBy(form.getNeededBy());
        return lineRepository.save(l);
    }

    @Transactional
    public void removeLine(Long id, Long lineId) {
        draft(id);
        RequisitionLine l = lineRepository.findById(lineId)
                .filter(x -> x.getRequisition().getId().equals(id))
                .orElseThrow(() -> new NotFoundException("Requisition line " + lineId));
        lineRepository.delete(l);
    }

    /** SUBMIT, RECALL (submitted -> draft), APPROVE, REJECT. */
    @Transactional
    public PurchaseRequisition changeStatus(Long id, String action, Long versionNo) {
        PurchaseRequisition r = repository.lockById(id).orElseThrow(() -> new NotFoundException("Requisition " + id));
        r.assertVersion(versionNo);
        switch (action) {
            case "SUBMIT" -> {
                require(r, RequisitionStatus.DRAFT, "submitted");
                if (lineRepository.findByRequisition(id).isEmpty()) {
                    throw new IllegalStateException("Add at least one line before submitting " + r.getRequisitionNo() + ".");
                }
                r.setStatus(RequisitionStatus.SUBMITTED.name());
            }
            case "RECALL" -> {
                require(r, RequisitionStatus.SUBMITTED, "recalled");
                r.setStatus(RequisitionStatus.DRAFT.name());
            }
            case "APPROVE" -> {
                require(r, RequisitionStatus.SUBMITTED, "approved");
                r.setStatus(RequisitionStatus.APPROVED.name());
            }
            case "REJECT" -> {
                require(r, RequisitionStatus.SUBMITTED, "rejected");
                r.setStatus(RequisitionStatus.REJECTED.name());
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return repository.save(r);
    }

    /** Order an APPROVED requisition from one supplier: DRAFT purchase order with its lines; the requisition CLOSES. */
    @Transactional
    public PurchaseOrder order(Long id, Long versionNo, OrderForm form) {
        PurchaseRequisition r = repository.lockById(id).orElseThrow(() -> new NotFoundException("Requisition " + id));
        r.assertVersion(versionNo);
        require(r, RequisitionStatus.APPROVED, "ordered");
        List<RequisitionLine> lines = lineRepository.findByRequisition(id);
        for (RequisitionLine l : lines) {
            if (!Boolean.TRUE.equals(l.getItem().getActive())) {
                throw new IllegalStateException(l.getItem().getSku() + " has been made inactive in inventory - it cannot be ordered.");
            }
        }
        PurchaseOrder po = orderService.createFromRequisition(r, lines, form);
        r.setStatus(RequisitionStatus.CLOSED.name());
        repository.save(r);
        return po;
    }

    private PurchaseRequisition draft(Long id) {
        PurchaseRequisition r = repository.lockById(id).orElseThrow(() -> new NotFoundException("Requisition " + id));
        if (!r.is(RequisitionStatus.DRAFT)) {
            throw new IllegalStateException(r.getRequisitionNo() + " is " + r.getStatus() + " - lines change only while DRAFT.");
        }
        return r;
    }

    private static void require(PurchaseRequisition r, RequisitionStatus status, String verb) {
        if (!r.is(status)) {
            throw new IllegalStateException(r.getRequisitionNo() + " is " + r.getStatus() + " - only a " + status + " requisition can be " + verb + ".");
        }
    }

    private Specification<PurchaseRequisition> spec(RequisitionFilter f) {
        return Specs.<PurchaseRequisition>all()
                .and(Specs.containsAny(f.q(), "requisitionNo", "requester.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("requestedOn", f.from()))
                .and(Specs.dateTo("requestedOn", f.to()));
    }
}

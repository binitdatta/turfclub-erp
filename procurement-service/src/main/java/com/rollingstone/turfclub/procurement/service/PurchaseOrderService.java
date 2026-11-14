package com.rollingstone.turfclub.procurement.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.procurement.domain.GoodsReceipt;
import com.rollingstone.turfclub.procurement.domain.InventoryItemRef;
import com.rollingstone.turfclub.procurement.domain.PoStatus;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrderLine;
import com.rollingstone.turfclub.procurement.domain.PurchaseRequisition;
import com.rollingstone.turfclub.procurement.domain.RequisitionLine;
import com.rollingstone.turfclub.procurement.domain.Supplier;
import com.rollingstone.turfclub.procurement.domain.SupplierStatus;
import com.rollingstone.turfclub.procurement.form.OrderForm;
import com.rollingstone.turfclub.procurement.form.OrderLineForm;
import com.rollingstone.turfclub.procurement.repository.GoodsReceiptRepository;
import com.rollingstone.turfclub.procurement.repository.PurchaseOrderLineRepository;
import com.rollingstone.turfclub.procurement.repository.PurchaseOrderRepository;
import com.rollingstone.turfclub.procurement.repository.SupplierRepository;

/**
 * Purchase orders (PO-YYYY-nnnnnn). DRAFT: lines can change; APPROVE (not by the user who raised it when
 * turfclub.procurement.separate-approver is on); SEND to the supplier; goods receipts move it to PART_RECEIVED /
 * RECEIVED. CANCEL until goods have been received. Approving creates no accounting entry - the liability arises when
 * goods are received (GOODS_RECEIVED, goods-received-not-invoiced 2110).
 */
@Service
@Transactional(readOnly = true)
public class PurchaseOrderService {

    public static final String PREFIX = "PO";

    public record OrderFilter(String q, String status, Long supplierId, LocalDate from, LocalDate to) {
    }

    private final PurchaseOrderRepository repository;
    private final PurchaseOrderLineRepository lineRepository;
    private final SupplierRepository supplierRepository;
    private final GoodsReceiptRepository receiptRepository;
    private final CatalogRefService catalog;
    private final DocumentNumberService numbers;
    private final ProcurementSettings settings;

    public PurchaseOrderService(PurchaseOrderRepository repository, PurchaseOrderLineRepository lineRepository,
                                SupplierRepository supplierRepository, GoodsReceiptRepository receiptRepository,
                                CatalogRefService catalog, DocumentNumberService numbers, ProcurementSettings settings) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.supplierRepository = supplierRepository;
        this.receiptRepository = receiptRepository;
        this.catalog = catalog;
        this.numbers = numbers;
        this.settings = settings;
    }

    public Page<PurchaseOrder> search(OrderFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<PurchaseOrder> export(OrderFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public PurchaseOrder get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Purchase order " + id));
    }

    public List<PurchaseOrderLine> lines(Long id) {
        return lineRepository.findByOrder(id);
    }

    public List<GoodsReceipt> receipts(Long id) {
        return receiptRepository.findByOrder(id);
    }

    public List<PurchaseOrder> open() {
        return repository.findOpen();
    }

    public List<PurchaseOrder> ofRequisition(Long requisitionId) {
        return repository.findByRequisition(requisitionId);
    }

    public BigDecimal total(Long id) {
        BigDecimal t = lineRepository.orderTotal(id);
        return t == null ? BigDecimal.ZERO : t.setScale(2, RoundingMode.HALF_UP);
    }

    public long countStatus(PoStatus status) {
        return repository.countStatus(status.name());
    }

    public BigDecimal openValue() {
        BigDecimal v = lineRepository.openValue();
        return v == null ? BigDecimal.ZERO : v.setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    public PurchaseOrder create(OrderForm form) {
        return newOrder(activeSupplier(form.getSupplierId()), form, settings.defaultEntityId(), null);
    }

    /** Called by RequisitionService: a DRAFT order with the requisition's lines. */
    @Transactional(propagation = Propagation.MANDATORY)
    public PurchaseOrder createFromRequisition(PurchaseRequisition requisition, List<RequisitionLine> lines, OrderForm form) {
        PurchaseOrder po = newOrder(activeSupplier(form.getSupplierId()), form, requisition.getEntityId(), requisition);
        short no = 0;
        for (RequisitionLine rl : lines) {
            PurchaseOrderLine l = new PurchaseOrderLine();
            l.setPurchaseOrder(po);
            l.setLineNo(++no);
            l.setItem(rl.getItem());
            l.setOrderedQty(rl.getQuantity());
            BigDecimal price = rl.getEstimatedUnitCost() != null && rl.getEstimatedUnitCost().signum() > 0
                    ? rl.getEstimatedUnitCost() : rl.getItem().getStandardCost();
            l.setUnitPrice(price.setScale(4, RoundingMode.HALF_UP));
            lineRepository.save(l);
        }
        return po;
    }

    @Transactional
    public PurchaseOrderLine addLine(Long id, OrderLineForm form) {
        PurchaseOrder po = draft(id);
        InventoryItemRef item = catalog.activeItem(form.getItemId());
        PurchaseOrderLine l = new PurchaseOrderLine();
        l.setPurchaseOrder(po);
        l.setLineNo((short) (lineRepository.maxLineNo(id) + 1));
        l.setItem(item);
        l.setOrderedQty(form.getOrderedQty().setScale(3, RoundingMode.HALF_UP));
        BigDecimal price = form.getUnitPrice() != null ? form.getUnitPrice() : item.getStandardCost();
        l.setUnitPrice(price.setScale(4, RoundingMode.HALF_UP));
        return lineRepository.save(l);
    }

    @Transactional
    public void removeLine(Long id, Long lineId) {
        draft(id);
        PurchaseOrderLine l = lineRepository.findById(lineId)
                .filter(x -> x.getPurchaseOrder().getId().equals(id))
                .orElseThrow(() -> new NotFoundException("Order line " + lineId));
        lineRepository.delete(l);
    }

    /** APPROVE, REOPEN (approved -> draft), SEND, CANCEL. */
    @Transactional
    public PurchaseOrder changeStatus(Long id, String action, Long versionNo) {
        PurchaseOrder po = repository.lockById(id).orElseThrow(() -> new NotFoundException("Purchase order " + id));
        po.assertVersion(versionNo);
        switch (action) {
            case "APPROVE" -> {
                require(po, PoStatus.DRAFT, "approved");
                if (lineRepository.findByOrder(id).isEmpty()) {
                    throw new IllegalStateException("Add at least one line before approving " + po.getPoNumber() + ".");
                }
                requireActive(po.getSupplier());
                if (settings.isSeparateApprover() && ActorContext.currentActor().equalsIgnoreCase(po.getCreatedBy())) {
                    throw new IllegalStateException("You raised " + po.getPoNumber() + " - another buyer must approve it.");
                }
                po.setStatus(PoStatus.APPROVED.name());
            }
            case "REOPEN" -> {
                require(po, PoStatus.APPROVED, "reopened");
                po.setStatus(PoStatus.DRAFT.name());
            }
            case "SEND" -> {
                require(po, PoStatus.APPROVED, "sent");
                requireActive(po.getSupplier());
                po.setStatus(PoStatus.SENT.name());
            }
            case "CANCEL" -> {
                if (!(po.is(PoStatus.DRAFT) || po.is(PoStatus.APPROVED) || po.is(PoStatus.SENT))) {
                    throw new IllegalStateException(po.getPoNumber() + " is " + po.getStatus() + " - goods have been received, it cannot be cancelled.");
                }
                if (receiptRepository.countDrafts(id) > 0) {
                    throw new IllegalStateException("Discard the draft goods receipt of " + po.getPoNumber() + " first.");
                }
                po.setStatus(PoStatus.CANCELLED.name());
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return repository.save(po);
    }

    /**
     * After a receipt is posted or reversed: SENT / PART_RECEIVED / RECEIVED from the lines' received quantities.
     * RECEIVED -> SENT is not a direct transition (trigger), so it goes through PART_RECEIVED.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refreshReceiptStatus(PurchaseOrder po, List<PurchaseOrderLine> lines) {
        boolean all = lines.stream().allMatch(l -> l.getReceivedQty().compareTo(l.getOrderedQty()) >= 0);
        boolean any = lines.stream().anyMatch(l -> l.getReceivedQty().signum() > 0);
        PoStatus target = all ? PoStatus.RECEIVED : any ? PoStatus.PART_RECEIVED : PoStatus.SENT;
        if (po.is(target)) {
            return;
        }
        // po is managed (often a lazy proxy from the receipt) - dirty checking writes it; flush keeps the two steps apart
        if (po.is(PoStatus.RECEIVED) && target == PoStatus.SENT) {
            po.setStatus(PoStatus.PART_RECEIVED.name());
            repository.flush();
        }
        po.setStatus(target.name());
        repository.flush();
    }

    private PurchaseOrder newOrder(Supplier supplier, OrderForm form, Long entityId, PurchaseRequisition requisition) {
        LocalDate on = form.getOrderedOn() != null ? form.getOrderedOn() : settings.clubNow().toLocalDate();
        PurchaseOrder po = new PurchaseOrder();
        po.setEntityId(entityId);
        po.setSupplier(supplier);
        po.setRequisition(requisition);
        po.setOrderedOn(on);
        po.setCurrency(form.getCurrency() == null ? "USD" : form.getCurrency().trim().toUpperCase(Locale.ROOT));
        po.setPoNumber(numbers.next(entityId, PREFIX, on));
        return repository.save(po);
    }

    private PurchaseOrder draft(Long id) {
        PurchaseOrder po = repository.lockById(id).orElseThrow(() -> new NotFoundException("Purchase order " + id));
        if (!po.is(PoStatus.DRAFT)) {
            throw new IllegalStateException(po.getPoNumber() + " is " + po.getStatus() + " - lines change only while DRAFT (reopen an APPROVED order).");
        }
        return po;
    }

    private Supplier activeSupplier(Long supplierId) {
        Supplier s = supplierRepository.findWithParty(supplierId)
                .orElseThrow(() -> new IllegalArgumentException("Supplier " + supplierId + " does not exist."));
        requireActive(s);
        return s;
    }

    private static void requireActive(Supplier s) {
        if (!s.is(SupplierStatus.ACTIVE)) {
            throw new IllegalStateException("Supplier " + s.getSupplierCode() + " is " + s.getStatus() + " - only ACTIVE suppliers get orders.");
        }
    }

    private static void require(PurchaseOrder po, PoStatus status, String verb) {
        if (!po.is(status)) {
            throw new IllegalStateException(po.getPoNumber() + " is " + po.getStatus() + " - only a " + status + " order can be " + verb + ".");
        }
    }

    private Specification<PurchaseOrder> spec(OrderFilter f) {
        return Specs.<PurchaseOrder>all()
                .and(Specs.containsAny(f.q(), "poNumber", "supplier.supplierCode", "supplier.party.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("supplier.id", f.supplierId()))
                .and(Specs.dateFrom("orderedOn", f.from()))
                .and(Specs.dateTo("orderedOn", f.to()));
    }
}

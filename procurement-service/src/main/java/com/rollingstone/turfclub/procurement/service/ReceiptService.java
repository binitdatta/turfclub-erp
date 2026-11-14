package com.rollingstone.turfclub.procurement.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.InventoryGlClasses;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.procurement.domain.GoodsReceipt;
import com.rollingstone.turfclub.procurement.domain.GoodsReceiptLine;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrderLine;
import com.rollingstone.turfclub.procurement.domain.ReceiptStatus;
import com.rollingstone.turfclub.procurement.domain.StockLocationRef;
import com.rollingstone.turfclub.procurement.form.ReceiptForm;
import com.rollingstone.turfclub.procurement.form.ReceiptLineForm;
import com.rollingstone.turfclub.procurement.integration.InventoryClient;
import com.rollingstone.turfclub.procurement.integration.InventoryClient.MovementRequest;
import com.rollingstone.turfclub.procurement.repository.GoodsReceiptLineRepository;
import com.rollingstone.turfclub.procurement.repository.GoodsReceiptRepository;
import com.rollingstone.turfclub.procurement.repository.PurchaseOrderLineRepository;
import com.rollingstone.turfclub.procurement.repository.PurchaseOrderRepository;

import jakarta.persistence.EntityManager;

/**
 * Goods receipts (GRN-YYYY-nnnnnn) against SENT / PART_RECEIVED orders.
 * <ul>
 *   <li>DRAFT: one line per outstanding order line (received = accepted = outstanding), editable.</li>
 *   <li>POST: inventory-service books each accepted quantity into stock at the order price (idempotent per receipt
 *       line), the order lines' received quantities grow, the order becomes PART_RECEIVED / RECEIVED, and one
 *       GOODS_RECEIVED[_FNB|_STORES] event per GL class is published (Dr inventory, Cr goods received not invoiced 2110).</li>
 *   <li>REVERSE: the stock goes back to the supplier (needs it still on hand), received quantities shrink, and
 *       GOODS_RETURNED[_FNB|_STORES] reverses the accounting.</li>
 * </ul>
 * The inventory calls run before any procurement row is changed: if this transaction then fails, posting again finds
 * the stock already booked (inventory answers 200 "repeated") and nothing is doubled.
 */
@Service
@Transactional(readOnly = true)
public class ReceiptService {

    public static final String PREFIX = "GRN";

    public record ReceiptFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    /** What a posting or reversal did. */
    public record Outcome(GoodsReceipt receipt, int stockLines, BigDecimal value, String orderStatus) {
    }

    private final GoodsReceiptRepository repository;
    private final GoodsReceiptLineRepository lineRepository;
    private final PurchaseOrderRepository orderRepository;
    private final PurchaseOrderLineRepository orderLineRepository;
    private final PurchaseOrderService orderService;
    private final CatalogRefService catalog;
    private final InventoryClient inventory;
    private final AccountingEventPublisher publisher;
    private final DocumentNumberService numbers;
    private final EntityManager entityManager;

    public ReceiptService(GoodsReceiptRepository repository, GoodsReceiptLineRepository lineRepository,
                          PurchaseOrderRepository orderRepository, PurchaseOrderLineRepository orderLineRepository,
                          PurchaseOrderService orderService, CatalogRefService catalog, InventoryClient inventory,
                          AccountingEventPublisher publisher, DocumentNumberService numbers, EntityManager entityManager) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.orderRepository = orderRepository;
        this.orderLineRepository = orderLineRepository;
        this.orderService = orderService;
        this.catalog = catalog;
        this.inventory = inventory;
        this.publisher = publisher;
        this.numbers = numbers;
        this.entityManager = entityManager;
    }

    public Page<GoodsReceipt> search(ReceiptFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<GoodsReceipt> export(ReceiptFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public GoodsReceipt get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Goods receipt " + id));
    }

    public List<GoodsReceiptLine> lines(Long id) {
        return lineRepository.findByReceipt(id);
    }

    public BigDecimal value(List<GoodsReceiptLine> lines) {
        return lines.stream().map(GoodsReceiptLine::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public List<GoodsReceipt> recent() {
        return repository.findRecent(PageRequest.of(0, 10));
    }

    public long postedSince(LocalDateTime since) {
        return repository.countPostedSince(since);
    }

    /** A DRAFT receipt for everything still outstanding on the order, into one location. */
    @Transactional
    public GoodsReceipt create(Long poId, ReceiptForm form) {
        PurchaseOrder po = orderRepository.lockById(poId).orElseThrow(() -> new NotFoundException("Purchase order " + poId));
        if (!po.isReceivable()) {
            throw new IllegalStateException(po.getPoNumber() + " is " + po.getStatus() + " - goods are received against SENT or PART_RECEIVED orders.");
        }
        if (repository.countDrafts(poId) > 0) {
            throw new IllegalStateException(po.getPoNumber() + " already has a draft goods receipt - post or discard it first.");
        }
        List<PurchaseOrderLine> outstanding = orderLineRepository.findByOrder(poId).stream()
                .filter(l -> l.getOutstanding().signum() > 0).toList();
        if (outstanding.isEmpty()) {
            throw new IllegalStateException("Nothing is outstanding on " + po.getPoNumber() + ".");
        }
        StockLocationRef location = catalog.location(form.getLocationId());
        PartyRef receivedBy = entityManager.find(PartyRef.class, form.getReceivedByPartyId());
        if (receivedBy == null) {
            throw new IllegalArgumentException("Party " + form.getReceivedByPartyId() + " does not exist.");
        }
        LocalDateTime at = location.getVenue().localNow().withNano(0);
        GoodsReceipt g = new GoodsReceipt();
        g.setPurchaseOrder(po);
        g.setReceivedBy(receivedBy);
        g.setReceivedAt(at);
        g.setReceiptNumber(numbers.next(po.getEntityId(), PREFIX, at.toLocalDate()));
        g = repository.save(g);
        for (PurchaseOrderLine pl : outstanding) {
            GoodsReceiptLine l = new GoodsReceiptLine();
            l.setReceipt(g);
            l.setPoLine(pl);
            l.setLocation(location);
            l.setReceivedQty(pl.getOutstanding());
            l.setAcceptedQty(pl.getOutstanding());
            lineRepository.save(l);
        }
        return g;
    }

    @Transactional
    public GoodsReceiptLine updateLine(Long id, ReceiptLineForm form) {
        draft(id);
        GoodsReceiptLine l = line(id, form.getLineId());
        l.assertVersion(form.getVersionNo());
        BigDecimal received = form.getReceivedQty().setScale(3, RoundingMode.HALF_UP);
        BigDecimal accepted = form.getAcceptedQty().setScale(3, RoundingMode.HALF_UP);
        if (accepted.compareTo(received) > 0) {
            throw new IllegalArgumentException("Accepted cannot exceed received.");
        }
        if (accepted.compareTo(l.getPoLine().getOutstanding()) > 0) {
            throw new IllegalArgumentException("Line " + l.getPoLine().getLineNo() + ": only " + plain(l.getPoLine().getOutstanding())
                    + " " + l.getPoLine().getItem().getUom() + " outstanding - accept at most that.");
        }
        l.setReceivedQty(received);
        l.setAcceptedQty(accepted);
        l.setLocation(catalog.location(form.getLocationId()));
        return lineRepository.save(l);
    }

    @Transactional
    public void removeLine(Long id, Long lineId) {
        draft(id);
        if (lineRepository.findByReceipt(id).size() <= 1) {
            throw new IllegalStateException("A receipt needs at least one line - discard the receipt instead.");
        }
        lineRepository.delete(line(id, lineId));
    }

    @Transactional
    public String discard(Long id, Long versionNo) {
        GoodsReceipt g = draft(id);
        g.assertVersion(versionNo);
        lineRepository.deleteAll(lineRepository.findByReceipt(id));
        lineRepository.flush();
        repository.delete(g);
        return g.getReceiptNumber();
    }

    @Transactional
    public Outcome post(Long id, Long versionNo) {
        GoodsReceipt g = draft(id);
        g.assertVersion(versionNo);
        PurchaseOrder po = g.getPurchaseOrder();
        if (!po.isReceivable()) {
            throw new IllegalStateException(po.getPoNumber() + " is " + po.getStatus() + " - it no longer takes goods.");
        }
        List<PurchaseOrderLine> orderLines = orderLineRepository.lockByOrder(po.getId());
        List<GoodsReceiptLine> lines = lineRepository.findByReceipt(id);
        Map<Long, BigDecimal> acceptedByOrderLine = new HashMap<>();
        lines.forEach(l -> acceptedByOrderLine.merge(l.getPoLine().getId(), l.getAcceptedQty(), BigDecimal::add));
        for (PurchaseOrderLine pl : orderLines) {
            BigDecimal accepted = acceptedByOrderLine.getOrDefault(pl.getId(), BigDecimal.ZERO);
            if (accepted.compareTo(pl.getOutstanding()) > 0) {
                throw new IllegalStateException("Line " + pl.getLineNo() + " (" + pl.getItem().getSku() + "): accepting " + plain(accepted)
                        + " but only " + plain(pl.getOutstanding()) + " outstanding - over-receipt.");
            }
        }
        List<GoodsReceiptLine> stocked = lines.stream().filter(l -> l.getAcceptedQty().signum() > 0).toList();
        if (stocked.isEmpty()) {
            throw new IllegalStateException("Nothing is accepted on " + g.getReceiptNumber() + " - discard it if everything was rejected.");
        }
        // 1. stock in (remote, idempotent per receipt line) before any local change
        for (GoodsReceiptLine l : stocked) {
            inventory.receive(request(l));
        }
        // 2. order lines and status
        for (PurchaseOrderLine pl : orderLines) {
            BigDecimal accepted = acceptedByOrderLine.getOrDefault(pl.getId(), BigDecimal.ZERO);
            if (accepted.signum() > 0) {
                pl.setReceivedQty(pl.getReceivedQty().add(accepted));
                orderLineRepository.save(pl);
            }
        }
        orderLineRepository.flush();
        g.setStatus(ReceiptStatus.POSTED.name());
        repository.save(g);
        orderService.refreshReceiptStatus(po, orderLines);
        // 3. accounting, one event per GL class
        BigDecimal total = publish(g, stocked, "GOODS_RECEIVED", "-", g.getReceivedAt().toLocalDate(), "Goods received ");
        return new Outcome(g, stocked.size(), total, po.getStatus());
    }

    @Transactional
    public Outcome reverse(Long id, Long versionNo) {
        GoodsReceipt g = repository.lockById(id).orElseThrow(() -> new NotFoundException("Goods receipt " + id));
        g.assertVersion(versionNo);
        if (!g.is(ReceiptStatus.POSTED)) {
            throw new IllegalStateException(g.getReceiptNumber() + " is " + g.getStatus() + " - only a POSTED receipt can be reversed.");
        }
        PurchaseOrder po = g.getPurchaseOrder();
        List<PurchaseOrderLine> orderLines = orderLineRepository.lockByOrder(po.getId());
        List<GoodsReceiptLine> stocked = lineRepository.findByReceipt(id).stream().filter(l -> l.getAcceptedQty().signum() > 0).toList();
        // 1. stock back to the supplier (remote, idempotent); fails while the goods are no longer on hand
        for (GoodsReceiptLine l : stocked) {
            inventory.supplierReturn(request(l));
        }
        // 2. order lines and status
        Map<Long, BigDecimal> acceptedByOrderLine = new HashMap<>();
        stocked.forEach(l -> acceptedByOrderLine.merge(l.getPoLine().getId(), l.getAcceptedQty(), BigDecimal::add));
        for (PurchaseOrderLine pl : orderLines) {
            BigDecimal accepted = acceptedByOrderLine.getOrDefault(pl.getId(), BigDecimal.ZERO);
            if (accepted.signum() > 0) {
                pl.setReceivedQty(pl.getReceivedQty().subtract(accepted).max(BigDecimal.ZERO));
                orderLineRepository.save(pl);
            }
        }
        orderLineRepository.flush();
        g.setStatus(ReceiptStatus.REVERSED.name());
        repository.save(g);
        orderService.refreshReceiptStatus(po, orderLines);
        LocalDate today = stocked.isEmpty() ? g.getReceivedAt().toLocalDate() : stocked.get(0).getLocation().getVenue().localNow().toLocalDate();
        BigDecimal total = publish(g, stocked, "GOODS_RETURNED", "-R-", today, "Goods returned - reversal of ");
        return new Outcome(g, stocked.size(), total, po.getStatus());
    }

    /**
     * One event per GL class. The outbox is unique on (entity, module, source reference), so the reference carries the
     * class: GRN-2026-000001-FEED on posting, GRN-2026-000001-R-FEED on reversal.
     */
    private BigDecimal publish(GoodsReceipt g, List<GoodsReceiptLine> lines, String base, String refInfix, LocalDate date, String text) {
        Map<String, BigDecimal> byClass = new LinkedHashMap<>();
        for (GoodsReceiptLine l : lines) {
            byClass.merge(catalog.glClassOf(l.getPoLine().getItem()), l.getValue(), BigDecimal::add);
        }
        PurchaseOrder po = g.getPurchaseOrder();
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> e : byClass.entrySet()) {
            total = total.add(e.getValue());
            if (e.getValue().signum() == 0) {
                continue;
            }
            publisher.publish(po.getEntityId(), InventoryGlClasses.eventCode(base, e.getKey()), g.getReceiptNumber() + refInfix + e.getKey(), date,
                    po.getCurrency(), e.getValue(), po.getSupplier().getParty().getId(),
                    text + g.getReceiptNumber() + " (" + po.getPoNumber() + ", " + po.getSupplier().getSupplierCode() + ", " + e.getKey() + ")");
        }
        return total;
    }

    private static MovementRequest request(GoodsReceiptLine l) {
        return new MovementRequest(l.getPoLine().getItem().getId(), l.getLocation().getId(), l.getAcceptedQty(),
                l.getPoLine().getUnitPrice(), GoodsReceiptLine.STOCK_REFERENCE, l.getId());
    }

    private GoodsReceipt draft(Long id) {
        GoodsReceipt g = repository.lockById(id).orElseThrow(() -> new NotFoundException("Goods receipt " + id));
        if (!g.is(ReceiptStatus.DRAFT)) {
            throw new IllegalStateException(g.getReceiptNumber() + " is " + g.getStatus() + " - only a DRAFT receipt can be changed or posted.");
        }
        return g;
    }

    private GoodsReceiptLine line(Long id, Long lineId) {
        return lineRepository.findByReceipt(id).stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new NotFoundException("Receipt line " + lineId));
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private Specification<GoodsReceipt> spec(ReceiptFilter f) {
        return Specs.<GoodsReceipt>all()
                .and(Specs.containsAny(f.q(), "receiptNumber", "purchaseOrder.poNumber", "purchaseOrder.supplier.party.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.timestampBetweenDays("receivedAt", f.from(), f.to()));
    }
}

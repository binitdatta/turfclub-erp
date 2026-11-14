package com.rollingstone.turfclub.procurement.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.procurement.domain.GoodsReceipt;
import com.rollingstone.turfclub.procurement.domain.GoodsReceiptLine;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrderLine;
import com.rollingstone.turfclub.procurement.domain.Supplier;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService.OrderFilter;
import com.rollingstone.turfclub.procurement.service.ReceiptService;
import com.rollingstone.turfclub.procurement.service.SupplierService;

/**
 * Procurement REST API (bearer tokens; GET needs SVC_READ or PROCUREMENT_VIEW). Accounts payable (Stage 8) matches
 * supplier invoices against these orders and receipts.
 * <ul>
 *   <li>GET /api/v1/suppliers, /api/v1/suppliers/{id}</li>
 *   <li>GET /api/v1/purchase-orders?status=&amp;supplierId= (latest 200), /api/v1/purchase-orders/{id} with lines</li>
 *   <li>GET /api/v1/goods-receipts/{id} with lines</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class ProcurementApiController {

    public record SupplierDto(Long id, String code, Long partyId, String name, int paymentTermsDays, String taxIdentifier, String status) {
        static SupplierDto of(Supplier s) {
            return new SupplierDto(s.getId(), s.getSupplierCode(), s.getParty().getId(), s.getParty().getDisplayName(),
                    s.getPaymentTermsDays() == null ? 0 : s.getPaymentTermsDays(), s.getTaxIdentifier(), s.getStatus());
        }
    }

    public record OrderLineDto(Long id, int lineNo, Long itemId, String sku, String uom, BigDecimal orderedQty, BigDecimal unitPrice,
                               BigDecimal receivedQty, BigDecimal outstanding, BigDecimal lineTotal) {
        static OrderLineDto of(PurchaseOrderLine l) {
            return new OrderLineDto(l.getId(), l.getLineNo(), l.getItem().getId(), l.getItem().getSku(), l.getItem().getUom(),
                    l.getOrderedQty(), l.getUnitPrice(), l.getReceivedQty(), l.getOutstanding(), l.getLineTotal());
        }
    }

    public record OrderDto(Long id, String poNumber, Long entityId, Long supplierId, String supplierCode, String supplierName,
                           LocalDate orderedOn, String currency, BigDecimal total, String status, List<OrderLineDto> lines) {
    }

    public record ReceiptLineDto(Long id, Long poLineId, String sku, String location, BigDecimal receivedQty, BigDecimal acceptedQty,
                                 BigDecimal unitPrice, BigDecimal value) {
        static ReceiptLineDto of(GoodsReceiptLine l) {
            return new ReceiptLineDto(l.getId(), l.getPoLine().getId(), l.getPoLine().getItem().getSku(), l.getLocation().getCode(),
                    l.getReceivedQty(), l.getAcceptedQty(), l.getPoLine().getUnitPrice(), l.getValue());
        }
    }

    public record ReceiptDto(Long id, String receiptNumber, Long poId, String poNumber, LocalDateTime receivedAt, String receivedBy,
                             BigDecimal value, String status, List<ReceiptLineDto> lines) {
    }

    private final SupplierService suppliers;
    private final PurchaseOrderService orders;
    private final ReceiptService receipts;

    public ProcurementApiController(SupplierService suppliers, PurchaseOrderService orders, ReceiptService receipts) {
        this.suppliers = suppliers;
        this.orders = orders;
        this.receipts = receipts;
    }

    @GetMapping("/suppliers")
    public List<SupplierDto> suppliers() {
        return suppliers.export(new SupplierService.SupplierFilter(null, null), Sort.by("supplierCode")).stream().map(SupplierDto::of).toList();
    }

    @GetMapping("/suppliers/{id}")
    public SupplierDto supplier(@PathVariable("id") Long id) {
        return SupplierDto.of(suppliers.get(id));
    }

    @GetMapping("/purchase-orders")
    public List<OrderDto> orders(@RequestParam(name = "status", required = false) String status,
                                 @RequestParam(name = "supplierId", required = false) Long supplierId) {
        return orders.search(new OrderFilter(null, status, supplierId, null, null), PageRequest.of(0, 200, Sort.by("id").descending()))
                .getContent().stream().map(o -> dto(o, null)).toList();
    }

    @GetMapping("/purchase-orders/{id}")
    public OrderDto order(@PathVariable("id") Long id) {
        PurchaseOrder po = orders.get(id);
        return dto(po, orders.lines(id).stream().map(OrderLineDto::of).toList());
    }

    @GetMapping("/goods-receipts/{id}")
    public ReceiptDto receipt(@PathVariable("id") Long id) {
        GoodsReceipt g = receipts.get(id);
        List<GoodsReceiptLine> lines = receipts.lines(id);
        return new ReceiptDto(g.getId(), g.getReceiptNumber(), g.getPurchaseOrder().getId(), g.getPurchaseOrder().getPoNumber(),
                g.getReceivedAt(), g.getReceivedBy().getDisplayName(), receipts.value(lines), g.getStatus(),
                lines.stream().map(ReceiptLineDto::of).toList());
    }

    private OrderDto dto(PurchaseOrder o, List<OrderLineDto> lines) {
        return new OrderDto(o.getId(), o.getPoNumber(), o.getEntityId(), o.getSupplier().getId(), o.getSupplier().getSupplierCode(),
                o.getSupplier().getParty().getDisplayName(), o.getOrderedOn(), o.getCurrency(), orders.total(o.getId()), o.getStatus(), lines);
    }
}

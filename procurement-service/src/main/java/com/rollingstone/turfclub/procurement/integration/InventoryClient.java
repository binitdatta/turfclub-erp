package com.rollingstone.turfclub.procurement.integration;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.integration.ServiceApiClient;

/**
 * inventory-service REST API (client credentials, svc-procurement). Goods receipts put stock in through
 * POST /api/v1/receipts and reversals take it out through POST /api/v1/supplier-returns; both are idempotent on
 * (referenceType, referenceId) = (GOODS_RECEIPT_LINE, line id), so a retried posting never doubles the stock.
 */
@Component
public class InventoryClient {

    public static final String MODULE = "INVENTORY";

    public record Reorder(Long itemId, String sku, String description, String uom, String category, BigDecimal onHand,
                          BigDecimal reorderPoint, BigDecimal suggested, BigDecimal standardCost) {
    }

    public record MovementRequest(Long itemId, Long locationId, BigDecimal quantity, BigDecimal unitCost, String referenceType,
                                  Long referenceId) {
    }

    public record Movement(Long id, String reference, String movementType, String sku, String location, BigDecimal quantity,
                           BigDecimal unitCost, BigDecimal value, LocalDateTime movedAt, boolean repeated) {
    }

    private final ServiceApiClient api;

    public InventoryClient(ServiceApiClient api) {
        this.api = api;
    }

    public List<Reorder> belowReorder() {
        Reorder[] rows = api.get(MODULE, "/api/v1/stock/below-reorder", Reorder[].class);
        return rows == null ? List.of() : Arrays.asList(rows);
    }

    public Movement receive(MovementRequest request) {
        return api.post(MODULE, "/api/v1/receipts", request, Movement.class);
    }

    public Movement supplierReturn(MovementRequest request) {
        return api.post(MODULE, "/api/v1/supplier-returns", request, Movement.class);
    }
}

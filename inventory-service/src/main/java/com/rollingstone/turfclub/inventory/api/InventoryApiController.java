package com.rollingstone.turfclub.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.inventory.domain.InventoryItem;
import com.rollingstone.turfclub.inventory.domain.StockLocation;
import com.rollingstone.turfclub.inventory.domain.StockMovement;
import com.rollingstone.turfclub.inventory.service.CatalogService;
import com.rollingstone.turfclub.inventory.service.StockService;
import com.rollingstone.turfclub.inventory.service.StockService.OnHand;
import com.rollingstone.turfclub.inventory.service.StockService.Reorder;
import com.rollingstone.turfclub.inventory.service.StockService.Result;

/**
 * Inventory REST API (bearer tokens; GET needs SVC_READ or INVENTORY_VIEW).
 * <ul>
 *   <li>GET /api/v1/items, /api/v1/items/{id} - item master with GL class</li>
 *   <li>GET /api/v1/locations</li>
 *   <li>GET /api/v1/stock?locationId=&amp;itemId= - stock on hand per item and location</li>
 *   <li>GET /api/v1/stock/below-reorder - items at or below the reorder point with a suggested order quantity</li>
 *   <li>POST /api/v1/receipts, /api/v1/supplier-returns - goods received / sent back by purchasing (svc-procurement or
 *       INVENTORY_MANAGE); idempotent on referenceType + referenceId: 201 when posted, 200 when already posted</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class InventoryApiController {

    public record ItemDto(Long id, String sku, String description, String category, String glClass, String uom,
                          BigDecimal standardCost, BigDecimal reorderPoint, boolean active) {
    }

    public record LocationDto(Long id, String venue, String code, String name) {
        static LocationDto of(StockLocation l) {
            return new LocationDto(l.getId(), l.getVenue().getCode(), l.getCode(), l.getName());
        }
    }

    public record MovementRequest(Long itemId, Long locationId, BigDecimal quantity, BigDecimal unitCost, String referenceType,
                                  Long referenceId) {
    }

    public record MovementDto(Long id, String reference, String movementType, String sku, String location, BigDecimal quantity,
                              BigDecimal unitCost, BigDecimal value, LocalDateTime movedAt, boolean repeated) {
        static MovementDto of(Result r) {
            StockMovement m = r.movement();
            StockLocation where = m.getToLocation() != null ? m.getToLocation() : m.getFromLocation();
            return new MovementDto(m.getId(), m.getReference(), m.getMovementType(), m.getItem().getSku(), where.getCode(),
                    m.getQuantity(), m.getUnitCost(), m.getValue(), m.getMovedAt(), r.repeated());
        }
    }

    private final CatalogService catalog;
    private final StockService stock;

    public InventoryApiController(CatalogService catalog, StockService stock) {
        this.catalog = catalog;
        this.stock = stock;
    }

    @GetMapping("/items")
    public List<ItemDto> items() {
        return catalog.activeItems().stream().map(this::dto).toList();
    }

    @GetMapping("/items/{id}")
    public ItemDto item(@PathVariable("id") Long id) {
        return dto(catalog.item(id));
    }

    @GetMapping("/locations")
    public List<LocationDto> locations() {
        return catalog.locations().stream().map(LocationDto::of).toList();
    }

    @GetMapping("/stock")
    public List<OnHand> onHand(@RequestParam(name = "locationId", required = false) Long locationId,
                               @RequestParam(name = "itemId", required = false) Long itemId) {
        return stock.onHand(null, locationId, null, itemId);
    }

    @GetMapping("/stock/below-reorder")
    public List<Reorder> belowReorder() {
        return stock.belowReorder();
    }

    @PostMapping("/receipts")
    @PreAuthorize("@inventory.canReceive(authentication)")
    public ResponseEntity<MovementDto> receive(@RequestBody MovementRequest request) {
        Result r = stock.receive(request.itemId(), request.locationId(), request.quantity(), request.unitCost(),
                request.referenceType(), request.referenceId());
        return ResponseEntity.status(r.repeated() ? HttpStatus.OK : HttpStatus.CREATED).body(MovementDto.of(r));
    }

    @PostMapping("/supplier-returns")
    @PreAuthorize("@inventory.canReceive(authentication)")
    public ResponseEntity<MovementDto> supplierReturn(@RequestBody MovementRequest request) {
        Result r = stock.supplierReturn(request.itemId(), request.locationId(), request.quantity(), request.unitCost(),
                request.referenceType(), request.referenceId());
        return ResponseEntity.status(r.repeated() ? HttpStatus.OK : HttpStatus.CREATED).body(MovementDto.of(r));
    }

    private ItemDto dto(InventoryItem i) {
        return new ItemDto(i.getId(), i.getSku(), i.getDescription(), i.getCategory().getCode(), catalog.glClassOf(i.getCategory()),
                i.getUom(), i.getStandardCost(), i.getReorderPoint(), Boolean.TRUE.equals(i.getActive()));
    }
}

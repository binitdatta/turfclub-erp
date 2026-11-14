package com.rollingstone.turfclub.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.InventoryGlClasses;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.inventory.domain.InventoryItem;
import com.rollingstone.turfclub.inventory.domain.MovementType;
import com.rollingstone.turfclub.inventory.domain.StockLocation;
import com.rollingstone.turfclub.inventory.domain.StockLot;
import com.rollingstone.turfclub.inventory.domain.StockMovement;
import com.rollingstone.turfclub.inventory.form.MovementForm;
import com.rollingstone.turfclub.inventory.repository.InventoryItemRepository;
import com.rollingstone.turfclub.inventory.repository.StockLocationRepository;
import com.rollingstone.turfclub.inventory.repository.StockLotRepository;
import com.rollingstone.turfclub.inventory.repository.StockMovementRepository;

/**
 * Stock movements and stock on hand. Every movement locks the item row (SELECT ... FOR UPDATE), so the
 * no-negative-stock check (here and in trg_stock_movement_guard_ins) cannot be raced. Values: the lot's unit cost,
 * else the item's standard cost (receipts: the purchase price). Manual movements post their accounting event with the
 * item category's GL class: ISSUE -> STOCK_ISSUE, ADJUSTMENT gain -> STOCK_GAIN, loss -> STOCK_ADJUSTMENT, RETURN ->
 * STOCK_RETURN; transfers post nothing. Receipts and returns raised by purchasing post nothing here - procurement
 * posts GOODS_RECEIVED / GOODS_RETURNED.
 */
@Service
@Transactional(readOnly = true)
public class StockService {

    public static final String REF_MANUAL = "MANUAL";

    public record MovementFilter(String q, String movementType, Long locationId, LocalDate from, LocalDate to) {
    }

    /** One row of v_stock_on_hand with item details and value at standard cost. */
    public record OnHand(Long itemId, String sku, String description, String uom, String category, Long locationId,
                         String locationCode, BigDecimal quantity, BigDecimal value) {
    }

    /** An item at or below its reorder point (stock across all locations). */
    public record Reorder(Long itemId, String sku, String description, String uom, String category, BigDecimal onHand,
                          BigDecimal reorderPoint, BigDecimal suggested, BigDecimal standardCost) {
    }

    private final StockMovementRepository repository;
    private final InventoryItemRepository itemRepository;
    private final StockLocationRepository locationRepository;
    private final StockLotRepository lotRepository;
    private final InventoryGlClasses glClasses;
    private final InventorySettings settings;
    private final AccountingEventPublisher publisher;
    private final JdbcTemplate jdbc;

    public StockService(StockMovementRepository repository, InventoryItemRepository itemRepository,
                        StockLocationRepository locationRepository, StockLotRepository lotRepository,
                        InventoryGlClasses glClasses, InventorySettings settings, AccountingEventPublisher publisher,
                        JdbcTemplate jdbc) {
        this.repository = repository;
        this.itemRepository = itemRepository;
        this.locationRepository = locationRepository;
        this.lotRepository = lotRepository;
        this.glClasses = glClasses;
        this.settings = settings;
        this.publisher = publisher;
        this.jdbc = jdbc;
    }

    public Page<StockMovement> search(MovementFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<StockMovement> export(MovementFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public StockMovement get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Movement " + id));
    }

    public List<StockMovement> recentOfItem(Long itemId) {
        return repository.findRecentOfItem(itemId, PageRequest.of(0, 25));
    }

    public List<StockMovement> recent() {
        return repository.findRecent(PageRequest.of(0, 12));
    }

    public long movementsToday() {
        return repository.countSince(settings.clubNow().toLocalDate().atStartOfDay());
    }

    /** Stock on hand per item and location (non-zero rows), optionally filtered. */
    public List<OnHand> onHand(String q, Long locationId, Long categoryId, Long itemId) {
        StringBuilder sql = new StringBuilder("SELECT v.item_id, v.sku, i.description, i.uom, c.code, v.location_id, v.location_code, "
                + "v.quantity_on_hand, i.standard_cost FROM inventory.v_stock_on_hand v JOIN inventory.inventory_item i ON i.id = v.item_id "
                + "JOIN inventory.item_category c ON c.id = i.category_id WHERE v.quantity_on_hand <> 0");
        List<Object> args = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            sql.append(" AND (LOWER(v.sku) LIKE ? OR LOWER(i.description) LIKE ?)");
            String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            args.add(pattern);
            args.add(pattern);
        }
        if (locationId != null) {
            sql.append(" AND v.location_id = ?");
            args.add(locationId);
        }
        if (categoryId != null) {
            sql.append(" AND i.category_id = ?");
            args.add(categoryId);
        }
        if (itemId != null) {
            sql.append(" AND v.item_id = ?");
            args.add(itemId);
        }
        sql.append(" ORDER BY v.sku, v.location_code");
        return jdbc.query(sql.toString(), (rs, n) -> {
            BigDecimal qty = rs.getBigDecimal(8);
            return new OnHand(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getLong(6),
                    rs.getString(7), qty, qty.multiply(rs.getBigDecimal(9)).setScale(2, RoundingMode.HALF_UP));
        }, args.toArray());
    }

    /** Quantity of the item (and lot) at the location. */
    public BigDecimal onHandAt(Long itemId, Long locationId, Long lotId) {
        BigDecimal qty = jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN m.to_location_id = ? THEN m.quantity ELSE -m.quantity END), 0) "
                + "FROM inventory.stock_movement m WHERE m.item_id = ? AND (m.to_location_id = ? OR m.from_location_id = ?) "
                + "AND (? IS NULL OR m.lot_id = ?)", BigDecimal.class, locationId, itemId, locationId, locationId, lotId, lotId);
        return qty == null ? BigDecimal.ZERO : qty;
    }

    /** Active items whose stock across all locations is at or below the reorder point (reorder point > 0). */
    public List<Reorder> belowReorder() {
        return jdbc.query("SELECT i.id, i.sku, i.description, i.uom, c.code, COALESCE(SUM(v.quantity_on_hand), 0) AS on_hand, "
                + "i.reorder_point, i.standard_cost FROM inventory.inventory_item i JOIN inventory.item_category c ON c.id = i.category_id "
                + "LEFT JOIN inventory.v_stock_on_hand v ON v.item_id = i.id WHERE i.is_active = TRUE AND i.reorder_point > 0 "
                + "GROUP BY i.id, i.sku, i.description, i.uom, c.code, i.reorder_point, i.standard_cost "
                + "HAVING COALESCE(SUM(v.quantity_on_hand), 0) <= i.reorder_point ORDER BY i.sku", (rs, n) -> {
                    BigDecimal onHand = rs.getBigDecimal(6);
                    BigDecimal point = rs.getBigDecimal(7);
                    // order back up to twice the reorder point
                    BigDecimal suggested = point.multiply(BigDecimal.valueOf(2)).subtract(onHand).max(BigDecimal.ZERO);
                    return new Reorder(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                            onHand, point, suggested, rs.getBigDecimal(8));
                });
    }

    /** Total stock value at standard cost. */
    public BigDecimal stockValue() {
        BigDecimal value = jdbc.queryForObject("SELECT COALESCE(SUM(v.quantity_on_hand * i.standard_cost), 0) FROM inventory.v_stock_on_hand v "
                + "JOIN inventory.inventory_item i ON i.id = v.item_id", BigDecimal.class);
        return value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    /** A manual movement from the movement form. */
    @Transactional
    public StockMovement post(MovementForm form) {
        MovementType type = MovementType.valueOf(form.getMovementType());
        if (type == MovementType.RECEIPT) {
            throw new IllegalArgumentException("Receipts come from purchasing (goods receipts); use an ADJUSTMENT gain for opening stock.");
        }
        Long from = form.getFromLocationId();
        Long to = form.getToLocationId();
        switch (type) {
            case ISSUE, RETURN -> to = null;
            case ADJUSTMENT -> {
                if ("GAIN".equals(form.getDirection())) {
                    from = null;
                } else {
                    to = null;
                }
            }
            default -> { }
        }
        if ((type == MovementType.ISSUE || type == MovementType.RETURN || type == MovementType.TRANSFER) && from == null) {
            throw new IllegalArgumentException("Select the location the stock leaves.");
        }
        if (type == MovementType.TRANSFER && to == null) {
            throw new IllegalArgumentException("Select the location the stock goes to.");
        }
        if (type == MovementType.TRANSFER && from.equals(to)) {
            throw new IllegalArgumentException("A transfer needs two different locations.");
        }
        if (type == MovementType.ADJUSTMENT && from == null && to == null) {
            throw new IllegalArgumentException("Select the location to adjust.");
        }
        StockMovement m = move(type, form.getItemId(), form.getLotId(), from, to, form.getQuantity(), null, REF_MANUAL, null);
        publish(m);
        return m;
    }

    /** Goods received by purchasing - idempotent per source reference; no accounting event (procurement posts it). */
    @Transactional
    public Result receive(Long itemId, Long locationId, BigDecimal quantity, BigDecimal unitCost, String referenceType, Long referenceId) {
        StockMovement existing = existing(MovementType.RECEIPT, referenceType, referenceId);
        if (existing != null) {
            return new Result(existing, true);
        }
        return new Result(move(MovementType.RECEIPT, itemId, null, null, locationId, quantity, unitCost, referenceType, referenceId), false);
    }

    /** Goods sent back to the supplier by purchasing (goods receipt reversed) - idempotent; no accounting event. */
    @Transactional
    public Result supplierReturn(Long itemId, Long locationId, BigDecimal quantity, BigDecimal unitCost, String referenceType,
                                 Long referenceId) {
        StockMovement existing = existing(MovementType.RETURN, referenceType, referenceId);
        if (existing != null) {
            return new Result(existing, true);
        }
        return new Result(move(MovementType.RETURN, itemId, null, locationId, null, quantity, unitCost, referenceType, referenceId), false);
    }

    public record Result(StockMovement movement, boolean repeated) {
    }

    private StockMovement existing(MovementType type, String referenceType, Long referenceId) {
        if (referenceType == null || referenceType.isBlank() || referenceId == null) {
            throw new IllegalArgumentException("referenceType and referenceId are required (they make the call idempotent).");
        }
        return repository.findByReference(type.name(), referenceType, referenceId).orElse(null);
    }

    private StockMovement move(MovementType type, Long itemId, Long lotId, Long fromId, Long toId, BigDecimal quantity,
                               BigDecimal unitCost, String referenceType, Long referenceId) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("The quantity must be positive.");
        }
        if (quantity.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException("At most 3 decimals in the quantity.");
        }
        InventoryItem item = itemRepository.lockById(itemId).orElseThrow(() -> new IllegalArgumentException("Item " + itemId + " does not exist."));
        StockLot lot = null;
        if (lotId != null) {
            lot = lotRepository.findById(lotId).orElseThrow(() -> new IllegalArgumentException("Lot " + lotId + " does not exist."));
            if (!lot.getItem().getId().equals(item.getId())) {
                throw new IllegalArgumentException("Lot " + lot.getLotNumber() + " belongs to another item.");
            }
        }
        StockLocation from = fromId == null ? null : locationRepository.findWithVenue(fromId)
                .orElseThrow(() -> new IllegalArgumentException("Location " + fromId + " does not exist."));
        StockLocation to = toId == null ? null : locationRepository.findWithVenue(toId)
                .orElseThrow(() -> new IllegalArgumentException("Location " + toId + " does not exist."));
        if (to != null && !Boolean.TRUE.equals(item.getActive())) {
            throw new IllegalStateException(item.getSku() + " is inactive - it cannot be taken into stock.");
        }
        if (from != null) {
            BigDecimal onHand = onHandAt(item.getId(), from.getId(), lotId);
            if (onHand.compareTo(quantity) < 0) {
                throw new IllegalStateException("Only " + onHand.stripTrailingZeros().toPlainString() + " " + item.getUom() + " of "
                        + item.getSku() + (lot == null ? "" : " lot " + lot.getLotNumber()) + " at " + from.getCode()
                        + " - stock cannot go negative.");
            }
        }
        StockMovement m = new StockMovement();
        m.setItem(item);
        m.setLot(lot);
        m.setFromLocation(from);
        m.setToLocation(to);
        m.setMovementType(type.name());
        m.setQuantity(quantity.setScale(3, RoundingMode.HALF_UP));
        m.setReferenceType(referenceType);
        m.setReferenceId(referenceId);
        StockLocation where = from != null ? from : to;
        m.setMovedAt(where.getVenue().localNow().withNano(0));
        m.setUnitCost((unitCost != null ? unitCost : lot != null ? lot.getUnitCost() : item.getStandardCost()).setScale(4, RoundingMode.HALF_UP));
        return repository.save(m);
    }

    private void publish(StockMovement m) {
        MovementType type = MovementType.valueOf(m.getMovementType());
        String base = switch (type) {
            case ISSUE -> "STOCK_ISSUE";
            case RETURN -> "STOCK_RETURN";
            case ADJUSTMENT -> m.getToLocation() != null ? "STOCK_GAIN" : "STOCK_ADJUSTMENT";
            default -> null;
        };
        BigDecimal value = m.getValue();
        if (base == null || value.signum() == 0) {
            return;
        }
        InventoryItem item = m.getItem();
        String code = glClasses.eventCodeFor(base, item.getCategory().getCode());
        StockLocation where = m.getFromLocation() != null ? m.getFromLocation() : m.getToLocation();
        publisher.publish(where.getVenue().getEntityId(), code, m.getReference(), m.getMovedAt().toLocalDate(), "USD", value, null,
                type + " " + m.getQuantity().stripTrailingZeros().toPlainString() + " " + item.getUom() + " " + item.getSku()
                        + " at " + where.getCode() + " (" + m.getReference() + ")");
    }

    private Specification<StockMovement> spec(MovementFilter f) {
        Specification<StockMovement> spec = Specs.<StockMovement>all()
                .and(Specs.containsAny(f.q(), "item.sku", "item.description"))
                .and(Specs.equal("movementType", f.movementType()));
        if (f.locationId() != null) {
            Long id = f.locationId();
            spec = spec.and((root, query, cb) -> {
                var from = root.join("fromLocation", jakarta.persistence.criteria.JoinType.LEFT);
                var to = root.join("toLocation", jakarta.persistence.criteria.JoinType.LEFT);
                return cb.or(cb.equal(from.get("id"), id), cb.equal(to.get("id"), id));
            });
        }
        if (f.from() != null) {
            LocalDateTime from = f.from().atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("movedAt"), from));
        }
        if (f.to() != null) {
            LocalDateTime to = f.to().plusDays(1).atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("movedAt"), to));
        }
        return spec;
    }
}

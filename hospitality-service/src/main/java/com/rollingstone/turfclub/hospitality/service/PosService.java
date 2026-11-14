package com.rollingstone.turfclub.hospitality.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.hospitality.domain.MenuItem;
import com.rollingstone.turfclub.hospitality.domain.OrderStatus;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.domain.PosOrder;
import com.rollingstone.turfclub.hospitality.domain.PosOrderLine;
import com.rollingstone.turfclub.hospitality.domain.Reservation;
import com.rollingstone.turfclub.hospitality.domain.ReservationStatus;
import com.rollingstone.turfclub.hospitality.domain.Tender;
import com.rollingstone.turfclub.hospitality.form.OrderForm;
import com.rollingstone.turfclub.hospitality.integration.MembershipClient;
import com.rollingstone.turfclub.hospitality.repository.MemberRefRepository;
import com.rollingstone.turfclub.hospitality.repository.MenuItemRepository;
import com.rollingstone.turfclub.hospitality.repository.OutletRepository;
import com.rollingstone.turfclub.hospitality.repository.PosOrderLineRepository;
import com.rollingstone.turfclub.hospitality.repository.PosOrderRepository;
import com.rollingstone.turfclub.hospitality.repository.ReservationRepository;

/**
 * POS orders (bills). Lines copy the item price and its sales tax (TAX_RATE_&lt;tax code&gt;, half-up to the cent) at entry.
 * OPEN -> SUBMITTED -> PAID; paying posts the net sales and the tax separately:
 * CASH / CARD: POS_SALE + POS_SALES_TAX (Dr cash on hand); MEMBER_ACCOUNT: POS_MEMBER_CHARGE + POS_MEMBER_TAX
 * (Dr AR - members, member in good standing). OPEN / SUBMITTED orders can be voided.
 */
@Service
@Transactional(readOnly = true)
public class PosService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record OrderFilter(String q, Long outletId, String status, LocalDate from, LocalDate to) {
    }

    private final PosOrderRepository repository;
    private final PosOrderLineRepository lineRepository;
    private final OutletRepository outletRepository;
    private final MenuItemRepository itemRepository;
    private final ReservationRepository reservationRepository;
    private final MemberRefRepository memberRepository;
    private final MembershipClient membership;
    private final HospitalitySettings settings;
    private final DocumentNumberService numbers;
    private final AccountingEventPublisher publisher;

    public PosService(PosOrderRepository repository, PosOrderLineRepository lineRepository, OutletRepository outletRepository,
                      MenuItemRepository itemRepository, ReservationRepository reservationRepository,
                      MemberRefRepository memberRepository, MembershipClient membership, HospitalitySettings settings,
                      DocumentNumberService numbers, AccountingEventPublisher publisher) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.outletRepository = outletRepository;
        this.itemRepository = itemRepository;
        this.reservationRepository = reservationRepository;
        this.memberRepository = memberRepository;
        this.membership = membership;
        this.settings = settings;
        this.numbers = numbers;
        this.publisher = publisher;
    }

    public Page<PosOrder> search(OrderFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<PosOrder> export(OrderFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public PosOrder get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Order " + id));
    }

    public List<PosOrderLine> lines(Long orderId) {
        return lineRepository.findByOrder(orderId);
    }

    public List<PosOrder> ofReservation(Long reservationId) {
        return repository.findByReservation(reservationId);
    }

    /** orderId -> total incl. tax, for grids. */
    public Map<Long, BigDecimal> totals(List<PosOrder> orders) {
        Map<Long, BigDecimal> totals = new HashMap<>();
        if (!orders.isEmpty()) {
            for (Object[] row : lineRepository.totals(orders.stream().map(PosOrder::getId).toList())) {
                totals.put((Long) row[0], (BigDecimal) row[1]);
            }
        }
        return totals;
    }

    public BigDecimal paidToday() {
        return repository.paidSince(settings.clubNow().toLocalDate().atStartOfDay());
    }

    @Transactional
    public PosOrder open(OrderForm form) {
        Outlet outlet = outletRepository.findWithVenue(form.getOutletId())
                .orElseThrow(() -> new IllegalArgumentException("Outlet " + form.getOutletId() + " does not exist."));
        PosOrder order = new PosOrder();
        order.setOutlet(outlet);
        Long memberId = form.getMemberId();
        if (form.getReservationId() != null) {
            Reservation r = reservationRepository.findDetailed(form.getReservationId())
                    .orElseThrow(() -> new IllegalArgumentException("Reservation " + form.getReservationId() + " does not exist."));
            if (!r.getOutlet().getId().equals(outlet.getId())) {
                throw new IllegalArgumentException("The reservation is for another outlet.");
            }
            if (!r.is(ReservationStatus.SEATED)) {
                throw new IllegalStateException("Seat the reservation before opening its bill.");
            }
            order.setReservation(r);
            if (memberId == null && r.getMember() != null) {
                memberId = r.getMember().getId();
            }
        }
        if (memberId != null) {
            Long id = memberId;
            order.setMember(memberRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Member " + id + " does not exist.")));
        }
        LocalDateTime now = outlet.getVenue().localNow().withNano(0);
        order.setOrderedAt(now);
        order.setCurrency("USD");
        order.setOrderNumber(numbers.next(outlet.getVenue().getEntityId(), "POS", now.toLocalDate()));
        order.setStatus(OrderStatus.OPEN.name());
        return repository.save(order);
    }

    @Transactional
    public PosOrderLine addLine(Long orderId, Long menuItemId, BigDecimal quantity) {
        PosOrder order = lockOpen(orderId);
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("The quantity must be positive.");
        }
        if (quantity.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException("At most 3 decimals in the quantity.");
        }
        MenuItem item = itemRepository.findById(menuItemId)
                .orElseThrow(() -> new IllegalArgumentException("Menu item " + menuItemId + " does not exist."));
        if (!item.getOutlet().getId().equals(order.getOutlet().getId())) {
            throw new IllegalArgumentException(item.getName() + " is not on this outlet's menu.");
        }
        if (!Boolean.TRUE.equals(item.getActive())) {
            throw new IllegalArgumentException(item.getName() + " is not available.");
        }
        BigDecimal net = quantity.multiply(item.getPrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = settings.taxRate(order.getOutlet().getVenue().getEntityId(), item.getTaxCode());
        BigDecimal tax = net.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        PosOrderLine line = new PosOrderLine();
        line.setOrder(order);
        line.setMenuItem(item);
        line.setQuantity(quantity.setScale(3, RoundingMode.HALF_UP));
        line.setUnitPrice(item.getPrice());
        line.setTaxAmount(tax);
        line.setLineTotal(net.add(tax));
        return lineRepository.save(line);
    }

    @Transactional
    public void removeLine(Long orderId, Long lineId) {
        lockOpen(orderId);
        PosOrderLine line = lineRepository.findById(lineId).orElseThrow(() -> new NotFoundException("Order line " + lineId));
        if (!line.getOrder().getId().equals(orderId)) {
            throw new IllegalArgumentException("The line belongs to another order.");
        }
        lineRepository.delete(line);
    }

    @Transactional
    public PosOrder submit(Long orderId, Long expectedVersion) {
        PosOrder order = lock(orderId, expectedVersion);
        if (!order.is(OrderStatus.OPEN)) {
            throw new IllegalStateException("Only an OPEN order can be submitted.");
        }
        if (lineRepository.findByOrder(orderId).isEmpty()) {
            throw new IllegalStateException("Add at least one item before submitting the order.");
        }
        order.setStatus(OrderStatus.SUBMITTED.name());
        return repository.save(order);
    }

    /** Settles a SUBMITTED order; returns the grand total. */
    @Transactional
    public BigDecimal pay(Long orderId, Long expectedVersion, Tender tender) {
        PosOrder order = lock(orderId, expectedVersion);
        if (!order.is(OrderStatus.SUBMITTED)) {
            throw new IllegalStateException("Only a SUBMITTED order can be paid - submit it first.");
        }
        List<PosOrderLine> lines = lineRepository.findByOrder(orderId);
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (PosOrderLine l : lines) {
            net = net.add(l.getNetAmount());
            tax = tax.add(l.getTaxAmount());
        }
        Long partyId = order.getMember() == null ? null : order.getMember().getParty().getId();
        String saleEvent = "POS_SALE";
        String taxEvent = "POS_SALES_TAX";
        if (tender == Tender.MEMBER_ACCOUNT) {
            if (order.getMember() == null) {
                throw new IllegalStateException("Only a member's order can be charged to a member account.");
            }
            membership.requireGoodStanding(order.getMember().getId());
            saleEvent = "POS_MEMBER_CHARGE";
            taxEvent = "POS_MEMBER_TAX";
        }
        order.setStatus(OrderStatus.PAID.name());
        repository.save(order);

        Long entityId = order.getOutlet().getVenue().getEntityId();
        LocalDate day = order.getOrderedAt().toLocalDate();
        String what = order.getOutlet().getName() + " " + order.getOrderNumber() + " (" + tender + ")";
        if (net.signum() > 0) {
            publisher.publish(entityId, saleEvent, order.getOrderNumber(), day, order.getCurrency(), net, partyId, "Sales " + what);
        }
        if (tax.signum() > 0) {
            publisher.publish(entityId, taxEvent, order.getOrderNumber() + "-TAX", day, order.getCurrency(), tax, partyId,
                    "Sales tax " + what);
        }
        return net.add(tax);
    }

    @Transactional
    public PosOrder voidOrder(Long orderId, Long expectedVersion) {
        PosOrder order = lock(orderId, expectedVersion);
        if (!order.is(OrderStatus.OPEN) && !order.is(OrderStatus.SUBMITTED)) {
            throw new IllegalStateException("Only an OPEN or SUBMITTED order can be voided.");
        }
        order.setStatus(OrderStatus.VOID.name());
        return repository.save(order);
    }

    /** SUBMITTED -> OPEN so lines can be corrected. */
    @Transactional
    public PosOrder reopen(Long orderId, Long expectedVersion) {
        PosOrder order = lock(orderId, expectedVersion);
        if (!order.is(OrderStatus.SUBMITTED)) {
            throw new IllegalStateException("Only a SUBMITTED order can be reopened.");
        }
        order.setStatus(OrderStatus.OPEN.name());
        return repository.save(order);
    }

    private PosOrder lockOpen(Long orderId) {
        PosOrder order = repository.lockById(orderId).orElseThrow(() -> new NotFoundException("Order " + orderId));
        if (!order.is(OrderStatus.OPEN)) {
            throw new IllegalStateException("Order " + order.getOrderNumber() + " is " + order.getStatus() + " - lines are locked.");
        }
        return order;
    }

    private PosOrder lock(Long id, Long expectedVersion) {
        PosOrder order = repository.lockById(id).orElseThrow(() -> new NotFoundException("Order " + id));
        order.assertVersion(expectedVersion);
        return order;
    }

    private Specification<PosOrder> spec(OrderFilter f) {
        Specification<PosOrder> spec = Specs.<PosOrder>all()
                .and(Specs.containsAny(f.q(), "orderNumber"))
                .and(Specs.equal("outlet.id", f.outletId()))
                .and(Specs.equal("status", f.status()));
        if (f.from() != null) {
            LocalDateTime from = f.from().atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("orderedAt"), from));
        }
        if (f.to() != null) {
            LocalDateTime to = f.to().plusDays(1).atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("orderedAt"), to));
        }
        return spec;
    }
}

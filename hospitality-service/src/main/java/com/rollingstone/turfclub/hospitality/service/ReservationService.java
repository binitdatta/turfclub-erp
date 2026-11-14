package com.rollingstone.turfclub.hospitality.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.hospitality.domain.DiningTable;
import com.rollingstone.turfclub.hospitality.domain.MemberRef;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.domain.Reservation;
import com.rollingstone.turfclub.hospitality.domain.ReservationStatus;
import com.rollingstone.turfclub.hospitality.form.ReservationForm;
import com.rollingstone.turfclub.hospitality.integration.MembershipClient;
import com.rollingstone.turfclub.hospitality.repository.DiningTableRepository;
import com.rollingstone.turfclub.hospitality.repository.MemberRefRepository;
import com.rollingstone.turfclub.hospitality.repository.OutletRepository;
import com.rollingstone.turfclub.hospitality.repository.ReservationRepository;

import jakarta.persistence.EntityManager;

/**
 * Table reservations (venue local time). Under a lock on the outlet: the table (given, or the smallest free one that
 * fits) must be active, big enough and free for the whole sitting, and the seats booked in the outlet at that time
 * may not exceed its capacity. A member must be in good standing (membership-service). HELD -> CONFIRMED -> SEATED ->
 * COMPLETED; HELD / CONFIRMED -> CANCELLED or NO_SHOW.
 */
@Service
@Transactional(readOnly = true)
public class ReservationService {

    public record ReservationFilter(Long outletId, String status, LocalDate from, LocalDate to, String q) {
    }

    private final ReservationRepository repository;
    private final OutletRepository outletRepository;
    private final DiningTableRepository tableRepository;
    private final MemberRefRepository memberRepository;
    private final MembershipClient membership;
    private final HospitalitySettings settings;
    private final EntityManager entityManager;

    public ReservationService(ReservationRepository repository, OutletRepository outletRepository,
                              DiningTableRepository tableRepository, MemberRefRepository memberRepository,
                              MembershipClient membership, HospitalitySettings settings, EntityManager entityManager) {
        this.repository = repository;
        this.outletRepository = outletRepository;
        this.tableRepository = tableRepository;
        this.memberRepository = memberRepository;
        this.membership = membership;
        this.settings = settings;
        this.entityManager = entityManager;
    }

    public Page<Reservation> search(ReservationFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<Reservation> export(ReservationFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public Reservation get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Reservation " + id));
    }

    public List<Reservation> onDay(LocalDate day) {
        return repository.findBetween(day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }

    @Transactional
    public Reservation create(ReservationForm form) {
        Outlet outlet = outletRepository.lockById(form.getOutletId())
                .orElseThrow(() -> new IllegalArgumentException("Outlet " + form.getOutletId() + " does not exist."));
        Long entityId = outlet.getVenue().getEntityId();
        int minutes = form.getMinutes() == null ? settings.reservationMinutes(entityId) : form.getMinutes();
        LocalDateTime start = form.getDate().atTime(form.getTime());
        LocalDateTime end = start.plusMinutes(minutes);
        if (start.isBefore(outlet.getVenue().localNow().minusMinutes(15))) {
            throw new IllegalArgumentException("A reservation cannot start in the past (venue time "
                    + outlet.getVenue().localNow().toLocalTime().withNano(0) + ").");
        }
        if (form.getMemberId() == null && form.getGuestPartyId() == null) {
            throw new IllegalArgumentException("Name the member or the guest the table is for.");
        }
        int size = form.getPartySize();

        Reservation r = new Reservation();
        r.setOutlet(outlet);
        if (form.getMemberId() != null) {
            membership.requireGoodStanding(form.getMemberId());
            r.setMember(memberRepository.findById(form.getMemberId())
                    .orElseThrow(() -> new IllegalArgumentException("Member " + form.getMemberId() + " does not exist.")));
        }
        if (form.getGuestPartyId() != null) {
            PartyRef guest = entityManager.find(PartyRef.class, form.getGuestPartyId());
            if (guest == null) {
                throw new IllegalArgumentException("Party " + form.getGuestPartyId() + " does not exist.");
            }
            r.setGuest(guest);
        }
        List<Reservation> overlapping = repository.findOverlapping(outlet.getId(), start, end, null);
        int seated = overlapping.stream().mapToInt(x -> x.getPartySize()).sum();
        if (seated + size > outlet.getCapacity()) {
            throw new IllegalStateException(outlet.getName() + " has " + (outlet.getCapacity() - seated)
                    + " seat(s) left at that time - capacity " + outlet.getCapacity() + ".");
        }
        r.setTable(chooseTable(outlet, form.getTableId(), size, overlapping));
        r.setReservationStart(start);
        r.setReservationEnd(end);
        r.setPartySize((short) size);
        r.setStatus(ReservationStatus.HELD.name());
        return repository.save(r);
    }

    private DiningTable chooseTable(Outlet outlet, Long tableId, int size, List<Reservation> overlapping) {
        Set<Long> taken = new HashSet<>();
        for (Reservation x : overlapping) {
            if (x.getTable() != null) {
                taken.add(x.getTable().getId());
            }
        }
        if (tableId != null) {
            DiningTable table = tableRepository.findById(tableId)
                    .orElseThrow(() -> new IllegalArgumentException("Table " + tableId + " does not exist."));
            if (!table.getOutlet().getId().equals(outlet.getId())) {
                throw new IllegalArgumentException("Table " + table.getTableCode() + " belongs to another outlet.");
            }
            if (!Boolean.TRUE.equals(table.getActive())) {
                throw new IllegalArgumentException("Table " + table.getTableCode() + " is not in service.");
            }
            if (table.getSeatCount() < size) {
                throw new IllegalArgumentException("Table " + table.getLabel() + " is too small for " + size + ".");
            }
            if (taken.contains(table.getId())) {
                throw new IllegalStateException("Table " + table.getTableCode() + " is already booked for that time.");
            }
            return table;
        }
        for (DiningTable table : tableRepository.findFitting(outlet.getId(), (short) size)) {
            if (!taken.contains(table.getId())) {
                return table;
            }
        }
        boolean hasTables = !tableRepository.findByOutlet(outlet.getId()).isEmpty();
        if (hasTables) {
            throw new IllegalStateException("No table for " + size + " is free in " + outlet.getName() + " at that time.");
        }
        return null; // outlets without tables (bars, banquets) book seats only
    }

    @Transactional
    public Reservation change(Long id, Long expectedVersion, String action) {
        Reservation r = repository.lockById(id).orElseThrow(() -> new NotFoundException("Reservation " + id));
        r.assertVersion(expectedVersion);
        switch (action) {
            case "CONFIRM" -> require(r, ReservationStatus.CONFIRMED, ReservationStatus.HELD);
            case "SEAT" -> require(r, ReservationStatus.SEATED, ReservationStatus.HELD, ReservationStatus.CONFIRMED);
            case "COMPLETE" -> require(r, ReservationStatus.COMPLETED, ReservationStatus.SEATED);
            case "CANCEL" -> require(r, ReservationStatus.CANCELLED, ReservationStatus.HELD, ReservationStatus.CONFIRMED);
            case "NO_SHOW" -> require(r, ReservationStatus.NO_SHOW, ReservationStatus.HELD, ReservationStatus.CONFIRMED);
            default -> throw new IllegalArgumentException("Unknown action " + action);
        }
        return repository.save(r);
    }

    private static void require(Reservation r, ReservationStatus target, ReservationStatus... from) {
        for (ReservationStatus s : from) {
            if (r.is(s)) {
                r.setStatus(target.name());
                return;
            }
        }
        throw new IllegalStateException("A " + r.getStatus() + " reservation cannot become " + target + ".");
    }

    public List<MemberRef> memberLookup(String q) {
        return memberRepository.search(q == null ? "" : q.trim(), PageRequest.of(0, 20));
    }

    private Specification<Reservation> spec(ReservationFilter f) {
        Specification<Reservation> spec = Specs.<Reservation>all()
                .and(Specs.equal("outlet.id", f.outletId()))
                .and(Specs.equal("status", f.status()));
        if (f.q() != null && !f.q().isBlank()) {
            // member and guest are optional: left joins, so a guest-only booking is still found by name
            String pattern = "%" + f.q().trim().toLowerCase(java.util.Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            spec = spec.and((root, query, cb) -> {
                var member = root.join("member", jakarta.persistence.criteria.JoinType.LEFT);
                var memberParty = member.join("party", jakarta.persistence.criteria.JoinType.LEFT);
                var guest = root.join("guest", jakarta.persistence.criteria.JoinType.LEFT);
                return cb.or(cb.like(cb.lower(member.get("memberNumber")), pattern, '!'),
                        cb.like(cb.lower(memberParty.get("displayName")), pattern, '!'),
                        cb.like(cb.lower(guest.get("displayName")), pattern, '!'));
            });
        }
        if (f.from() != null) {
            LocalDateTime from = f.from().atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("reservationStart"), from));
        }
        if (f.to() != null) {
            LocalDateTime to = f.to().plusDays(1).atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("reservationStart"), to));
        }
        return spec;
    }
}

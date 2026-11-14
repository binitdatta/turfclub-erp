package com.rollingstone.turfclub.hospitality.service;

import java.math.BigDecimal;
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

import com.rollingstone.turfclub.common.fees.FeeForm;
import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.hospitality.domain.BookingStatus;
import com.rollingstone.turfclub.hospitality.domain.ClubEvent;
import com.rollingstone.turfclub.hospitality.domain.EventBooking;
import com.rollingstone.turfclub.hospitality.domain.EventStatus;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.form.BookingForm;
import com.rollingstone.turfclub.hospitality.form.EventForm;
import com.rollingstone.turfclub.hospitality.integration.MembershipClient;
import com.rollingstone.turfclub.hospitality.repository.ClubEventRepository;
import com.rollingstone.turfclub.hospitality.repository.EventBookingRepository;
import com.rollingstone.turfclub.hospitality.repository.MemberRefRepository;
import com.rollingstone.turfclub.hospitality.repository.OutletRepository;

import jakarta.persistence.EntityManager;

/**
 * Club events and bookings. Capacity (at most the outlet's) is enforced under a lock on the event row and by
 * trg_event_booking_guard_*; the event shows SOLD_OUT while full. A member books for themself plus at most the plan's
 * guests and must be in good standing. Confirming a booking charges attendees x price (EVENT_BOOKING, Dr AR members /
 * Cr events revenue); cancelling a confirmed booking reverses it (EVENT_BOOKING_CANCEL). The price per attendee is the
 * fee HOSPITALITY / EVENT_&lt;event code&gt;.
 */
@Service
@Transactional(readOnly = true)
public class EventService {

    public record EventFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    private final ClubEventRepository repository;
    private final EventBookingRepository bookingRepository;
    private final OutletRepository outletRepository;
    private final MemberRefRepository memberRepository;
    private final MembershipClient membership;
    private final HospitalitySettings settings;
    private final FeeService fees;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public EventService(ClubEventRepository repository, EventBookingRepository bookingRepository,
                        OutletRepository outletRepository, MemberRefRepository memberRepository, MembershipClient membership,
                        HospitalitySettings settings, FeeService fees, AccountingEventPublisher publisher,
                        EntityManager entityManager) {
        this.repository = repository;
        this.bookingRepository = bookingRepository;
        this.outletRepository = outletRepository;
        this.memberRepository = memberRepository;
        this.membership = membership;
        this.settings = settings;
        this.fees = fees;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    public Page<ClubEvent> search(EventFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ClubEvent> export(EventFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public ClubEvent get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Event " + id));
    }

    public List<EventBooking> bookings(Long eventId) {
        return bookingRepository.findByEvent(eventId);
    }

    public long booked(Long eventId) {
        return bookingRepository.booked(eventId);
    }

    public List<ClubEvent> upcoming() {
        return repository.findUpcoming(settings.clubNow().toLocalDate().atStartOfDay());
    }

    /** eventId -> places booked, for grids. */
    public Map<Long, Long> bookedByEvent(List<ClubEvent> events) {
        Map<Long, Long> booked = new HashMap<>();
        if (!events.isEmpty()) {
            for (Object[] row : bookingRepository.bookedByEvent(events.stream().map(ClubEvent::getId).toList())) {
                booked.put((Long) row[0], ((Number) row[1]).longValue());
            }
        }
        return booked;
    }

    public BigDecimal price(ClubEvent event) {
        return settings.eventPrice(event.getOutlet().getVenue().getEntityId(), event.getFeeCode())
                .map(FeeSchedule::getAmount).orElse(BigDecimal.ZERO);
    }

    public EventForm form(ClubEvent event) {
        EventForm f = new EventForm();
        f.setId(event.getId());
        f.setVersionNo(event.getVersionNo());
        f.setOutletId(event.getOutlet().getId());
        f.setEventCode(event.getEventCode());
        f.setTitle(event.getTitle());
        f.setStartAt(event.getStartAt());
        f.setEndAt(event.getEndAt());
        f.setCapacity(event.getCapacity());
        f.setPrice(price(event));
        return f;
    }

    @Transactional
    public ClubEvent save(EventForm form) {
        if (!form.getEndAt().isAfter(form.getStartAt())) {
            throw new IllegalArgumentException("The event must end after it starts.");
        }
        ClubEvent event;
        if (form.getId() == null) {
            Outlet outlet = outletRepository.findWithVenue(form.getOutletId())
                    .orElseThrow(() -> new IllegalArgumentException("Outlet " + form.getOutletId() + " does not exist."));
            if (repository.countCode(form.getEventCode()) > 0) {
                throw new IllegalArgumentException("Event code " + form.getEventCode() + " is already used.");
            }
            if (form.getStartAt().isBefore(outlet.getVenue().localNow())) {
                throw new IllegalArgumentException("An event cannot start in the past.");
            }
            event = new ClubEvent();
            event.setOutlet(outlet);
            event.setEventCode(form.getEventCode());
            event.setStatus(EventStatus.DRAFT.name());
        } else {
            event = repository.lockById(form.getId()).orElseThrow(() -> new NotFoundException("Event " + form.getId()));
            event.assertVersion(form.getVersionNo());
            if (event.is(EventStatus.COMPLETED) || event.is(EventStatus.CANCELLED)) {
                throw new IllegalStateException("A " + event.getStatus() + " event cannot be changed.");
            }
        }
        if (form.getCapacity() > event.getOutlet().getCapacity()) {
            throw new IllegalArgumentException(event.getOutlet().getName() + " holds at most " + event.getOutlet().getCapacity() + ".");
        }
        if (event.getId() != null && form.getCapacity() < bookingRepository.booked(event.getId())) {
            throw new IllegalArgumentException("The capacity is below the " + bookingRepository.booked(event.getId()) + " places already booked.");
        }
        event.setTitle(form.getTitle().trim());
        event.setStartAt(form.getStartAt());
        event.setEndAt(form.getEndAt());
        event.setCapacity(form.getCapacity());
        ClubEvent saved = repository.save(event);
        if (saved.getId() != null && !saved.is(EventStatus.DRAFT)) {
            refreshSoldOut(saved);
        }
        savePrice(saved, form.getPrice());
        return saved;
    }

    /** Keeps the price in the fee schedule (HOSPITALITY / EVENT_<code>). */
    private void savePrice(ClubEvent event, BigDecimal price) {
        Long entityId = event.getOutlet().getVenue().getEntityId();
        FeeSchedule existing = settings.eventPrice(entityId, event.getFeeCode()).orElse(null);
        FeeForm fee = existing == null ? new FeeForm() : FeeForm.from(existing);
        if (existing == null) {
            fee.setEntityId(entityId);
            fee.setModuleCode("HOSPITALITY");
            fee.setFeeCode(event.getFeeCode());
            fee.setCurrency("USD");
            fee.setActive(true);
        } else if (existing.getAmount().compareTo(price) == 0) {
            return;
        }
        String description = "Price per attendee - " + event.getTitle();
        fee.setDescription(description.length() > 250 ? description.substring(0, 250) : description);
        fee.setAmount(price.setScale(2));
        fees.save(fee);
    }

    @Transactional
    public ClubEvent change(Long id, Long expectedVersion, String action) {
        ClubEvent event = repository.lockById(id).orElseThrow(() -> new NotFoundException("Event " + id));
        event.assertVersion(expectedVersion);
        switch (action) {
            case "PUBLISH" -> {
                if (!event.is(EventStatus.DRAFT)) {
                    throw new IllegalStateException("Only a DRAFT event can be published.");
                }
                event.setStatus(EventStatus.PUBLISHED.name());
            }
            case "COMPLETE" -> {
                if (!event.is(EventStatus.PUBLISHED) && !event.is(EventStatus.SOLD_OUT)) {
                    throw new IllegalStateException("Only a published event can be completed.");
                }
                if (event.getEndAt().isAfter(event.getOutlet().getVenue().localNow())) {
                    throw new IllegalStateException("The event ends at " + event.getEndAt() + " - complete it afterwards.");
                }
                event.setStatus(EventStatus.COMPLETED.name());
            }
            case "CANCEL" -> {
                if (event.is(EventStatus.COMPLETED) || event.is(EventStatus.CANCELLED)) {
                    throw new IllegalStateException("A " + event.getStatus() + " event cannot be cancelled.");
                }
                for (EventBooking b : bookingRepository.findByEvent(id)) {
                    if (b.is(BookingStatus.PENDING) || b.is(BookingStatus.CONFIRMED)) {
                        cancelLocked(bookingRepository.lockById(b.getId()).orElseThrow(), event);
                    }
                }
                event.setStatus(EventStatus.CANCELLED.name());
            }
            default -> throw new IllegalArgumentException("Unknown action " + action);
        }
        return repository.save(event);
    }

    @Transactional
    public EventBooking book(Long eventId, BookingForm form) {
        ClubEvent event = repository.lockById(eventId).orElseThrow(() -> new NotFoundException("Event " + eventId));
        if (!event.is(EventStatus.PUBLISHED)) {
            throw new IllegalStateException("Bookings are taken only while the event is PUBLISHED (it is " + event.getStatus() + ").");
        }
        if (form.getMemberId() == null && form.getPartyId() == null) {
            throw new IllegalArgumentException("Name the member or the party booking.");
        }
        EventBooking booking = new EventBooking();
        booking.setEvent(event);
        if (form.getMemberId() != null) {
            MembershipClient.Standing standing = membership.requireGoodStanding(form.getMemberId());
            if (form.getAttendees() > 1 + standing.maxGuests()) {
                throw new IllegalArgumentException("Plan " + standing.plan() + " allows " + standing.maxGuests()
                        + " guest(s) - at most " + (1 + standing.maxGuests()) + " places for this member.");
            }
            booking.setMember(memberRepository.findById(form.getMemberId()).orElseThrow());
        }
        if (form.getPartyId() != null) {
            PartyRef party = entityManager.find(PartyRef.class, form.getPartyId());
            if (party == null) {
                throw new IllegalArgumentException("Party " + form.getPartyId() + " does not exist.");
            }
            booking.setParty(party);
        }
        long left = event.getCapacity() - bookingRepository.booked(eventId);
        if (form.getAttendees() > left) {
            throw new IllegalStateException("Only " + left + " place(s) left at " + event.getTitle() + ".");
        }
        booking.setAttendees(form.getAttendees());
        booking.setStatus(BookingStatus.PENDING.name());
        EventBooking saved = bookingRepository.save(booking);
        entityManager.flush();
        refreshSoldOut(event);
        return saved;
    }

    @Transactional
    public EventBooking confirm(Long bookingId, Long expectedVersion) {
        EventBooking b = lockBooking(bookingId, expectedVersion);
        if (!b.is(BookingStatus.PENDING)) {
            throw new IllegalStateException("Only a PENDING booking can be confirmed.");
        }
        ClubEvent event = repository.lockById(b.getEvent().getId()).orElseThrow();
        b.setStatus(BookingStatus.CONFIRMED.name());
        bookingRepository.save(b);
        BigDecimal amount = price(event).multiply(BigDecimal.valueOf(b.getAttendees())).setScale(2);
        if (amount.signum() > 0) {
            publisher.publish(event.getOutlet().getVenue().getEntityId(), "EVENT_BOOKING", b.getReference(),
                    event.getStartAt().toLocalDate(), "USD", amount, b.getChargedPartyId(),
                    shorten(b.getAttendees() + " x " + event.getTitle() + " (" + event.getEventCode() + ") " + b.getBookedFor()));
        }
        return b;
    }

    @Transactional
    public EventBooking cancel(Long bookingId, Long expectedVersion) {
        EventBooking b = lockBooking(bookingId, expectedVersion);
        ClubEvent event = repository.lockById(b.getEvent().getId()).orElseThrow();
        cancelLocked(b, event);
        entityManager.flush();
        refreshSoldOut(event);
        return b;
    }

    @Transactional
    public EventBooking attended(Long bookingId, Long expectedVersion) {
        EventBooking b = lockBooking(bookingId, expectedVersion);
        if (!b.is(BookingStatus.CONFIRMED)) {
            throw new IllegalStateException("Only a CONFIRMED booking can be marked attended.");
        }
        b.setStatus(BookingStatus.ATTENDED.name());
        return bookingRepository.save(b);
    }

    private void cancelLocked(EventBooking b, ClubEvent event) {
        if (!b.is(BookingStatus.PENDING) && !b.is(BookingStatus.CONFIRMED)) {
            throw new IllegalStateException("A " + b.getStatus() + " booking cannot be cancelled.");
        }
        boolean wasConfirmed = b.is(BookingStatus.CONFIRMED);
        b.setStatus(BookingStatus.CANCELLED.name());
        bookingRepository.save(b);
        BigDecimal amount = price(event).multiply(BigDecimal.valueOf(b.getAttendees())).setScale(2);
        if (wasConfirmed && amount.signum() > 0) {
            publisher.publish(event.getOutlet().getVenue().getEntityId(), "EVENT_BOOKING_CANCEL", b.getReference() + "-C",
                    event.getStartAt().toLocalDate(), "USD", amount, b.getChargedPartyId(),
                    shorten("Cancelled " + b.getAttendees() + " x " + event.getTitle() + " (" + event.getEventCode() + ") " + b.getBookedFor()));
        }
    }

    /** PUBLISHED <-> SOLD_OUT as places run out / free up. */
    private void refreshSoldOut(ClubEvent event) {
        long booked = bookingRepository.booked(event.getId());
        if (event.is(EventStatus.PUBLISHED) && booked >= event.getCapacity()) {
            event.setStatus(EventStatus.SOLD_OUT.name());
            repository.save(event);
        } else if (event.is(EventStatus.SOLD_OUT) && booked < event.getCapacity()) {
            event.setStatus(EventStatus.PUBLISHED.name());
            repository.save(event);
        }
    }

    private EventBooking lockBooking(Long id, Long expectedVersion) {
        EventBooking b = bookingRepository.lockById(id).orElseThrow(() -> new NotFoundException("Booking " + id));
        b.assertVersion(expectedVersion);
        return b;
    }

    private static String shorten(String text) {
        return text.length() <= 250 ? text : text.substring(0, 247) + "...";
    }

    public LocalDateTime now() {
        return settings.clubNow();
    }

    private Specification<ClubEvent> spec(EventFilter f) {
        Specification<ClubEvent> spec = Specs.<ClubEvent>all()
                .and(Specs.containsAny(f.q(), "eventCode", "title"))
                .and(Specs.equal("status", f.status()));
        if (f.from() != null) {
            LocalDateTime from = f.from().atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("startAt"), from));
        }
        if (f.to() != null) {
            LocalDateTime to = f.to().plusDays(1).atStartOfDay();
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("startAt"), to));
        }
        return spec;
    }
}

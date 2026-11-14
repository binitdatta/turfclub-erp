package com.rollingstone.turfclub.hospitality.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.hospitality.domain.ClubEvent;
import com.rollingstone.turfclub.hospitality.domain.OrderStatus;
import com.rollingstone.turfclub.hospitality.domain.Reservation;
import com.rollingstone.turfclub.hospitality.domain.ReservationStatus;
import com.rollingstone.turfclub.hospitality.repository.PosOrderRepository;

@Service
@Transactional(readOnly = true)
public class HospitalityDashboardService {

    /** value is a count, or an amount when money is true. */
    public record Stat(String label, BigDecimal value, boolean money, String icon, String link) {
    }

    private final ReservationService reservationService;
    private final PosService posService;
    private final EventService eventService;
    private final PosOrderRepository orderRepository;
    private final HospitalitySettings settings;

    public HospitalityDashboardService(ReservationService reservationService, PosService posService, EventService eventService,
                                       PosOrderRepository orderRepository, HospitalitySettings settings) {
        this.reservationService = reservationService;
        this.posService = posService;
        this.eventService = eventService;
        this.orderRepository = orderRepository;
        this.settings = settings;
    }

    public LocalDate today() {
        return settings.clubNow().toLocalDate();
    }

    public List<Stat> stats() {
        LocalDate today = today();
        List<Reservation> todays = reservationService.onDay(today);
        long live = todays.stream().filter(r -> ReservationStatus.blocksTable(r.getStatus())).count();
        long covers = todays.stream().filter(r -> ReservationStatus.blocksTable(r.getStatus())).mapToLong(Reservation::getPartySize).sum();
        List<Stat> stats = new ArrayList<>();
        stats.add(count("Reservations today", live, "bi-calendar-check", "/reservations?from=" + today + "&to=" + today));
        stats.add(count("Covers today", covers, "bi-people", "/reservations?from=" + today + "&to=" + today));
        stats.add(count("Open bills", orderRepository.countByStatus(OrderStatus.OPEN.name())
                + orderRepository.countByStatus(OrderStatus.SUBMITTED.name()), "bi-receipt", "/orders?status=OPEN"));
        stats.add(new Stat("Sales today (incl. tax)", posService.paidToday(), true, "bi-cash-stack", "/orders?status=PAID&from=" + today));
        stats.add(count("Upcoming events", eventService.upcoming().size(), "bi-calendar-event", "/events"));
        stats.add(count("Seated now", todays.stream().filter(r -> r.is(ReservationStatus.SEATED)).count(), "bi-cup-hot", "/reservations?status=SEATED"));
        return stats;
    }

    private static Stat count(String label, long value, String icon, String link) {
        return new Stat(label, BigDecimal.valueOf(value), false, icon, link);
    }

    public List<Reservation> todaysReservations() {
        return reservationService.onDay(today());
    }

    public List<ClubEvent> upcomingEvents() {
        return eventService.upcoming();
    }
}

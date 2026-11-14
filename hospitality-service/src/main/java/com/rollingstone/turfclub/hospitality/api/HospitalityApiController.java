package com.rollingstone.turfclub.hospitality.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.hospitality.domain.ClubEvent;
import com.rollingstone.turfclub.hospitality.domain.MenuItem;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.domain.Reservation;
import com.rollingstone.turfclub.hospitality.service.EventService;
import com.rollingstone.turfclub.hospitality.service.OutletService;
import com.rollingstone.turfclub.hospitality.service.ReservationService;

/**
 * Hospitality REST API (bearer tokens; GET needs SVC_READ or HOSPITALITY_VIEW).
 * <ul>
 *   <li>GET /api/v1/outlets</li>
 *   <li>GET /api/v1/outlets/{id}/menu - active items with price and tax code</li>
 *   <li>GET /api/v1/reservations?date= - the day sheet (venue local time)</li>
 *   <li>GET /api/v1/events - upcoming events with places left and price</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class HospitalityApiController {

    public record OutletDto(Long id, String venue, String code, String name, String type, int capacity) {
        static OutletDto of(Outlet o) {
            return new OutletDto(o.getId(), o.getVenue().getCode(), o.getCode(), o.getName(), o.getOutletType(), o.getCapacity());
        }
    }

    public record MenuItemDto(Long id, String sku, String name, BigDecimal price, String taxCode) {
        static MenuItemDto of(MenuItem i) {
            return new MenuItemDto(i.getId(), i.getSku(), i.getName(), i.getPrice(), i.getTaxCode());
        }
    }

    public record ReservationDto(Long id, String outlet, String table, LocalDateTime start, LocalDateTime end, int partySize,
                                 String bookedFor, String status) {
        static ReservationDto of(Reservation r) {
            return new ReservationDto(r.getId(), r.getOutlet().getCode(), r.getTable() == null ? null : r.getTable().getTableCode(),
                    r.getReservationStart(), r.getReservationEnd(), r.getPartySize(), r.getBookedFor(), r.getStatus());
        }
    }

    public record EventDto(Long id, String code, String title, String outlet, LocalDateTime startAt, LocalDateTime endAt,
                           int capacity, long booked, long placesLeft, BigDecimal price, String status) {
    }

    private final OutletService outletService;
    private final ReservationService reservationService;
    private final EventService eventService;

    public HospitalityApiController(OutletService outletService, ReservationService reservationService, EventService eventService) {
        this.outletService = outletService;
        this.reservationService = reservationService;
        this.eventService = eventService;
    }

    @GetMapping("/outlets")
    public List<OutletDto> outlets() {
        return outletService.all().stream().map(OutletDto::of).toList();
    }

    @GetMapping("/outlets/{id}/menu")
    public List<MenuItemDto> menu(@PathVariable("id") Long id) {
        outletService.get(id);
        return outletService.activeMenu(id).stream().map(MenuItemDto::of).toList();
    }

    @GetMapping("/reservations")
    public List<ReservationDto> reservations(@RequestParam(name = "date", required = false)
                                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate day = date == null ? eventService.now().toLocalDate() : date;
        return reservationService.onDay(day).stream().map(ReservationDto::of).toList();
    }

    @GetMapping("/events")
    public List<EventDto> events() {
        List<ClubEvent> events = eventService.upcoming();
        Map<Long, Long> booked = eventService.bookedByEvent(events);
        return events.stream().map(e -> {
            long b = booked.getOrDefault(e.getId(), 0L);
            return new EventDto(e.getId(), e.getEventCode(), e.getTitle(), e.getOutlet().getCode(), e.getStartAt(), e.getEndAt(),
                    e.getCapacity(), b, Math.max(0, e.getCapacity() - b), eventService.price(e), e.getStatus());
        }).toList();
    }
}

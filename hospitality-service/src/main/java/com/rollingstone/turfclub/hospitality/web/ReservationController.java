package com.rollingstone.turfclub.hospitality.web;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.hospitality.domain.DiningTable;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.domain.Reservation;
import com.rollingstone.turfclub.hospitality.domain.ReservationStatus;
import com.rollingstone.turfclub.hospitality.form.ReservationForm;
import com.rollingstone.turfclub.hospitality.repository.MemberRefRepository;
import com.rollingstone.turfclub.hospitality.service.HospitalitySettings;
import com.rollingstone.turfclub.hospitality.service.OutletService;
import com.rollingstone.turfclub.hospitality.service.PosService;
import com.rollingstone.turfclub.hospitality.service.ReservationService;
import com.rollingstone.turfclub.hospitality.service.ReservationService.ReservationFilter;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Table reservations: day sheet / register with export, booking form, status actions, reservation page with its bills. */
@Controller
@RequestMapping("/reservations")
public class ReservationController {

    /** Tables of one outlet for the optional table picker. */
    public record TableGroup(Outlet outlet, List<DiningTable> tables) {
    }

    private final ReservationService service;
    private final OutletService outletService;
    private final PosService posService;
    private final MemberRefRepository memberRepository;
    private final HospitalitySettings settings;
    private final ExcelExporter excel;

    public ReservationController(ReservationService service, OutletService outletService, PosService posService,
                                 MemberRefRepository memberRepository, HospitalitySettings settings, ExcelExporter excel) {
        this.service = service;
        this.outletService = outletService;
        this.posService = posService;
        this.memberRepository = memberRepository;
        this.settings = settings;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "outletId", required = false) Long outletId,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @RequestParam(name = "q", required = false) String q,
                       @PageableDefault(size = 50, sort = "reservationStart") Pageable pageable, Model model) {
        ReservationFilter filter = new ReservationFilter(outletId, status, from, to, q);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("outlets", outletService.all());
        model.addAttribute("statuses", ReservationStatus.values());
        return "hospitality/reservations/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "outletId", required = false) Long outletId,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @RequestParam(name = "q", required = false) String q,
                       @PageableDefault(sort = "reservationStart") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<Reservation>> columns = List.of(
                ExcelColumn.of("Outlet", (Reservation r) -> r.getOutlet().getCode(), 10),
                ExcelColumn.of("Start (venue)", Reservation::getReservationStart, 18),
                ExcelColumn.of("End (venue)", Reservation::getReservationEnd, 18),
                ExcelColumn.of("Table", (Reservation r) -> r.getTable() == null ? "" : r.getTable().getTableCode(), 8),
                ExcelColumn.of("Party", Reservation::getPartySize, 7),
                ExcelColumn.of("Member", (Reservation r) -> r.getMember() == null ? "" : r.getMember().getLabel(), 30),
                ExcelColumn.of("Guest", (Reservation r) -> r.getGuest() == null ? "" : r.getGuest().getDisplayName(), 24),
                ExcelColumn.of("Status", Reservation::getStatus, 11),
                ExcelColumn.of("Booked By", Reservation::getCreatedBy, 16));
        excel.export(response, "reservations", "Reservations", columns,
                service.export(new ReservationFilter(outletId, status, from, to, q), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "outletId", required = false) Long outletId, Model model) {
        ReservationForm form = new ReservationForm();
        form.setOutletId(outletId);
        form.setDate(settings.clubNow().toLocalDate());
        form.setTime(LocalTime.of(19, 0));
        return form(form, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") ReservationForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, model);
        }
        try {
            Reservation r = service.create(form);
            redirect.addFlashAttribute("success", "Reservation held for " + r.getPartySize() + " at "
                    + r.getReservationStart().toLocalTime() + (r.getTable() == null ? "" : ", table " + r.getTable().getTableCode()) + ".");
            return "redirect:/reservations/" + r.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        model.addAttribute("reservation", service.get(id));
        model.addAttribute("orders", posService.ofReservation(id));
        return "hospitality/reservations/view";
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         @RequestParam(name = "back", required = false) String back, RedirectAttributes redirect) {
        try {
            Reservation r = service.change(id, versionNo, action);
            redirect.addFlashAttribute("success", "Reservation " + r.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "list".equals(back) ? "redirect:/reservations" : "redirect:/reservations/" + id;
    }

    private String form(ReservationForm form, Model model) {
        model.addAttribute("form", form);
        List<Outlet> outlets = outletService.all();
        model.addAttribute("outlets", outlets);
        model.addAttribute("tableGroups", outlets.stream()
                .map(o -> new TableGroup(o, outletService.tables(o.getId()).stream().filter(t -> Boolean.TRUE.equals(t.getActive())).toList()))
                .filter(g -> !g.tables().isEmpty()).toList());
        model.addAttribute("memberLabel", form.getMemberId() == null ? ""
                : memberRepository.findById(form.getMemberId()).map(m -> m.getLabel()).orElse(""));
        return "hospitality/reservations/form";
    }
}

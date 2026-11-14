package com.rollingstone.turfclub.hospitality.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
import com.rollingstone.turfclub.hospitality.domain.OrderStatus;
import com.rollingstone.turfclub.hospitality.domain.PosOrder;
import com.rollingstone.turfclub.hospitality.domain.PosOrderLine;
import com.rollingstone.turfclub.hospitality.domain.Tender;
import com.rollingstone.turfclub.hospitality.form.OrderForm;
import com.rollingstone.turfclub.hospitality.service.OutletService;
import com.rollingstone.turfclub.hospitality.service.PosService;
import com.rollingstone.turfclub.hospitality.service.PosService.OrderFilter;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** POS orders: register with export, open a bill, the bill (lines, submit, pay, void). */
@Controller
@RequestMapping("/orders")
public class OrderController {

    private final PosService service;
    private final OutletService outletService;
    private final ExcelExporter excel;

    public OrderController(PosService service, OutletService outletService, ExcelExporter excel) {
        this.service = service;
        this.outletService = outletService;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "outletId", required = false) Long outletId,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "orderedAt", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        OrderFilter filter = new OrderFilter(q, outletId, status, from, to);
        Page<PosOrder> page = service.search(filter, pageable);
        model.addAttribute("page", page);
        model.addAttribute("totals", service.totals(page.getContent()));
        model.addAttribute("filter", filter);
        model.addAttribute("outlets", outletService.all());
        model.addAttribute("statuses", OrderStatus.values());
        return "hospitality/orders/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "outletId", required = false) Long outletId,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "orderedAt", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<PosOrder> orders = service.export(new OrderFilter(q, outletId, status, from, to), pageable.getSort());
        Map<Long, BigDecimal> totals = service.totals(orders);
        List<ExcelColumn<PosOrder>> columns = List.of(
                ExcelColumn.of("Order", PosOrder::getOrderNumber, 18),
                ExcelColumn.of("Ordered (venue)", PosOrder::getOrderedAt, 18),
                ExcelColumn.of("Outlet", (PosOrder o) -> o.getOutlet().getCode(), 10),
                ExcelColumn.of("Member", (PosOrder o) -> o.getMember() == null ? "" : o.getMember().getLabel(), 30),
                ExcelColumn.of("Total incl. Tax", (PosOrder o) -> totals.getOrDefault(o.getId(), BigDecimal.ZERO), 14),
                ExcelColumn.of("Currency", PosOrder::getCurrency, 9),
                ExcelColumn.of("Status", PosOrder::getStatus, 10),
                ExcelColumn.of("Opened By", PosOrder::getCreatedBy, 16));
        excel.export(response, "pos-orders", "POS Orders", columns, orders);
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "outletId", required = false) Long outletId,
                         @RequestParam(name = "reservationId", required = false) Long reservationId, Model model) {
        OrderForm form = new OrderForm();
        form.setOutletId(outletId);
        form.setReservationId(reservationId);
        model.addAttribute("form", form);
        model.addAttribute("outlets", outletService.all());
        return "hospitality/orders/form";
    }

    @PostMapping
    public String open(@Valid @ModelAttribute("form") OrderForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            model.addAttribute("outlets", outletService.all());
            return "hospitality/orders/form";
        }
        try {
            PosOrder order = service.open(form);
            redirect.addFlashAttribute("success", "Bill " + order.getOrderNumber() + " opened.");
            return "redirect:/orders/" + order.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            model.addAttribute("outlets", outletService.all());
            return "hospitality/orders/form";
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        PosOrder order = service.get(id);
        List<PosOrderLine> lines = service.lines(id);
        BigDecimal net = lines.stream().map(PosOrderLine::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = lines.stream().map(PosOrderLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        model.addAttribute("order", order);
        model.addAttribute("lines", lines);
        model.addAttribute("net", net);
        model.addAttribute("tax", tax);
        model.addAttribute("total", net.add(tax));
        model.addAttribute("menu", outletService.activeMenu(order.getOutlet().getId()));
        model.addAttribute("tenders", Tender.values());
        return "hospitality/orders/view";
    }

    @PostMapping("/{id}/lines")
    public String addLine(@PathVariable("id") Long id, @RequestParam("menuItemId") Long menuItemId,
                          @RequestParam(name = "quantity", defaultValue = "1") BigDecimal quantity, RedirectAttributes redirect) {
        try {
            PosOrderLine line = service.addLine(id, menuItemId, quantity);
            redirect.addFlashAttribute("success", line.getQuantity().stripTrailingZeros().toPlainString() + " x "
                    + line.getMenuItem().getName() + " added (" + line.getLineTotal() + " incl. tax).");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/orders/" + id;
    }

    @PostMapping("/{id}/lines/{lineId}/delete")
    public String removeLine(@PathVariable("id") Long id, @PathVariable("lineId") Long lineId, RedirectAttributes redirect) {
        try {
            service.removeLine(id, lineId);
            redirect.addFlashAttribute("success", "Line removed.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/orders/" + id;
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         @RequestParam(name = "tender", required = false) String tender, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "SUBMIT" -> {
                    service.submit(id, versionNo);
                    redirect.addFlashAttribute("success", "Bill submitted - take payment.");
                }
                case "REOPEN" -> {
                    service.reopen(id, versionNo);
                    redirect.addFlashAttribute("success", "Bill reopened for changes.");
                }
                case "PAY" -> {
                    Tender t = Tender.valueOf(tender == null ? "CASH" : tender);
                    BigDecimal total = service.pay(id, versionNo, t);
                    redirect.addFlashAttribute("success", "Paid " + total + " by " + t + " - sales and tax sent to the GL.");
                }
                case "VOID" -> {
                    service.voidOrder(id, versionNo);
                    redirect.addFlashAttribute("success", "Bill voided.");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/orders/" + id;
    }
}

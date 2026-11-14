package com.rollingstone.turfclub.wagering.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.PoolSettlement;
import com.rollingstone.turfclub.wagering.service.SettlementService;
import com.rollingstone.turfclub.wagering.service.SettlementService.SettlementFilter;

import jakarta.servlet.http.HttpServletResponse;

/** Pool settlements report: handle, takeout, net pool per settled pool. */
@Controller
@RequestMapping("/settlements")
public class SettlementController {

    private final SettlementService service;
    private final ExcelExporter excel;

    public SettlementController(SettlementService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "betType", required = false) String betType,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "settledAt", direction = Sort.Direction.DESC) Pageable pageable,
                       Model model) {
        SettlementFilter filter = new SettlementFilter(q, betType, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("betTypes", BetType.values());
        return "wagering/settlements/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "betType", required = false) String betType,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "settledAt", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<PoolSettlement>> columns = List.of(
                ExcelColumn.of("Settlement", PoolSettlement::getSettlementRef, 18),
                ExcelColumn.of("Settled (UTC)", PoolSettlement::getSettledAt, 18),
                ExcelColumn.of("Meeting", (PoolSettlement s) -> s.getPool().getRace().getMeeting().getMeetingCode(), 18),
                ExcelColumn.of("Race", (PoolSettlement s) -> s.getPool().getRace().getLabel(), 28),
                ExcelColumn.of("Bet Type", (PoolSettlement s) -> s.getPool().getBetType(), 11),
                ExcelColumn.of("Gross Handle", PoolSettlement::getGrossHandle, 14),
                ExcelColumn.of("Takeout", PoolSettlement::getTakeoutAmount, 12),
                ExcelColumn.of("Net Pool", PoolSettlement::getNetPool, 14),
                ExcelColumn.of("Currency", (PoolSettlement s) -> s.getPool().getCurrency(), 9),
                ExcelColumn.of("Settled By", PoolSettlement::getCreatedBy, 16));
        excel.export(response, "pool-settlements", "Pool Settlements", columns,
                service.export(new SettlementFilter(q, betType, from, to), pageable.getSort()));
    }
}

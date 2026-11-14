package com.rollingstone.turfclub.prizes.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.prizes.domain.AwardStatus;
import com.rollingstone.turfclub.prizes.domain.AwardType;
import com.rollingstone.turfclub.prizes.domain.PrizeAward;
import com.rollingstone.turfclub.prizes.service.AwardService;
import com.rollingstone.turfclub.prizes.service.AwardService.AwardFilter;

import jakarta.servlet.http.HttpServletResponse;

/** Prize money awards across races: grid with export, pay one award. */
@Controller
@RequestMapping("/awards")
public class AwardController {

    private final AwardService service;
    private final ExcelExporter excel;

    public AwardController(AwardService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "awardType", required = false) String awardType,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        AwardFilter filter = new AwardFilter(q, awardType, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("types", AwardType.values());
        model.addAttribute("statuses", AwardStatus.values());
        return "prizes/awards/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "awardType", required = false) String awardType,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<PrizeAward>> columns = List.of(
                ExcelColumn.of("Date", (PrizeAward a) -> a.getResult().getEntry().getRace().getMeeting().getMeetingDate(), 12),
                ExcelColumn.of("Meeting", (PrizeAward a) -> a.getResult().getEntry().getRace().getMeeting().getMeetingCode(), 18),
                ExcelColumn.of("Race", (PrizeAward a) -> a.getResult().getEntry().getRace().getLabel(), 28),
                ExcelColumn.of("Position", (PrizeAward a) -> a.getResult().getFinishPosition(), 9),
                ExcelColumn.of("Horse", (PrizeAward a) -> a.getResult().getEntry().getHorse().getRegisteredName(), 24),
                ExcelColumn.of("Type", PrizeAward::getAwardType, 10),
                ExcelColumn.of("Beneficiary", (PrizeAward a) -> a.getBeneficiary().getLabel(), 30),
                ExcelColumn.of("Gross", PrizeAward::getGrossAmount, 13),
                ExcelColumn.of("Withheld", PrizeAward::getWithholdingAmount, 12),
                ExcelColumn.of("Net", PrizeAward::getNetAmount, 13),
                ExcelColumn.of("Currency", PrizeAward::getCurrency, 9),
                ExcelColumn.of("Status", PrizeAward::getStatus, 12),
                ExcelColumn.of("Updated By", PrizeAward::getUpdatedBy, 16));
        excel.export(response, "prize-awards", "Prize Awards", columns,
                service.export(new AwardFilter(q, awardType, status, from, to), pageable.getSort()));
    }

    @PostMapping("/{id}/pay")
    public String pay(@PathVariable("id") Long id, @RequestParam(name = "versionNo", required = false) Long versionNo,
                      @RequestParam(name = "raceId", required = false) Long raceId, RedirectAttributes redirect) {
        try {
            PrizeAward award = service.pay(id, versionNo);
            redirect.addFlashAttribute("success", "Paid " + award.getNetAmount() + " " + award.getCurrency() + " to "
                    + award.getBeneficiary().getDisplayName() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return raceId == null ? "redirect:/awards" : "redirect:/races/" + raceId;
    }
}

package com.rollingstone.turfclub.racing.web;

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
import org.springframework.web.bind.annotation.RequestParam;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.racing.domain.RaceCardRow;
import com.rollingstone.turfclub.racing.domain.RaceResult;
import com.rollingstone.turfclub.racing.service.RaceCardService;
import com.rollingstone.turfclub.racing.service.RaceCardService.CardFilter;
import com.rollingstone.turfclub.racing.service.ResultService;
import com.rollingstone.turfclub.racing.service.ResultService.ResultFilter;

import jakarta.servlet.http.HttpServletResponse;

/** Reports: race card (v_race_card) and results, both filterable and exportable. */
@Controller
public class ReportController {

    private final RaceCardService cardService;
    private final ResultService resultService;
    private final ExcelExporter excel;

    public ReportController(RaceCardService cardService, ResultService resultService, ExcelExporter excel) {
        this.cardService = cardService;
        this.resultService = resultService;
        this.excel = excel;
    }

    @GetMapping("/race-card")
    public String raceCard(@RequestParam(name = "q", required = false) String q,
                           @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                           @RequestParam(name = "meetingCode", required = false) String meetingCode,
                           @PageableDefault(size = 50, sort = {"meetingDate", "raceNo", "saddleclothNo"}) Pageable pageable, Model model) {
        CardFilter filter = new CardFilter(q, from, to, meetingCode);
        model.addAttribute("page", cardService.search(filter, pageable));
        model.addAttribute("filter", filter);
        return "racing/reports/race-card";
    }

    @GetMapping("/race-card/export")
    public void raceCardExport(@RequestParam(name = "q", required = false) String q,
                               @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               @RequestParam(name = "meetingCode", required = false) String meetingCode,
                               @PageableDefault(sort = {"meetingDate", "raceNo", "saddleclothNo"}) Pageable pageable,
                               HttpServletResponse response) throws IOException {
        List<ExcelColumn<RaceCardRow>> columns = List.of(
                ExcelColumn.of("Date", RaceCardRow::getMeetingDate, 12),
                ExcelColumn.of("Meeting", RaceCardRow::getMeetingCode, 18),
                ExcelColumn.of("Race", RaceCardRow::getRaceNo, 6),
                ExcelColumn.of("Race Name", RaceCardRow::getRaceName, 28),
                ExcelColumn.of("Start", RaceCardRow::getScheduledStart, 18),
                ExcelColumn.of("Cloth", RaceCardRow::getSaddleclothNo, 7),
                ExcelColumn.of("Horse", RaceCardRow::getRegisteredName, 24),
                ExcelColumn.of("Registration No", RaceCardRow::getRegistrationNo, 15),
                ExcelColumn.of("Jockey", RaceCardRow::getJockeyName, 22),
                ExcelColumn.of("Trainer", RaceCardRow::getTrainerName, 22),
                ExcelColumn.of("Status", RaceCardRow::getEntryStatus, 12));
        excel.export(response, "race-card", "Race Card", columns,
                cardService.export(new CardFilter(q, from, to, meetingCode), pageable.getSort()));
    }

    @GetMapping("/results")
    public String results(@RequestParam(name = "q", required = false) String q,
                          @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          @RequestParam(name = "officialOnly", required = false, defaultValue = "true") Boolean officialOnly,
                          @PageableDefault(size = 50, sort = "entry.race.scheduledStart", direction = Sort.Direction.DESC) Pageable pageable,
                          Model model) {
        ResultFilter filter = new ResultFilter(q, from, to, officialOnly);
        model.addAttribute("page", resultService.search(filter, pageable));
        model.addAttribute("filter", filter);
        return "racing/reports/results";
    }

    @GetMapping("/results/export")
    public void resultsExport(@RequestParam(name = "q", required = false) String q,
                              @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                              @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                              @RequestParam(name = "officialOnly", required = false, defaultValue = "true") Boolean officialOnly,
                              @PageableDefault(sort = "entry.race.scheduledStart", direction = Sort.Direction.DESC) Pageable pageable,
                              HttpServletResponse response) throws IOException {
        List<ExcelColumn<RaceResult>> columns = List.of(
                ExcelColumn.of("Date", (RaceResult r) -> r.getEntry().getRace().getMeeting().getMeetingDate(), 12),
                ExcelColumn.of("Meeting", (RaceResult r) -> r.getEntry().getRace().getMeeting().getMeetingCode(), 18),
                ExcelColumn.of("Race", (RaceResult r) -> r.getEntry().getRace().getLabel(), 28),
                ExcelColumn.of("Position", RaceResult::getFinishPosition, 9),
                ExcelColumn.of("Cloth", (RaceResult r) -> r.getEntry().getSaddleclothNo(), 7),
                ExcelColumn.of("Horse", (RaceResult r) -> r.getEntry().getHorse().getRegisteredName(), 24),
                ExcelColumn.of("Jockey", (RaceResult r) -> r.getEntry().getJockey() == null ? "" : r.getEntry().getJockey().getDisplayName(), 22),
                ExcelColumn.of("Trainer", (RaceResult r) -> r.getEntry().getTrainer() == null ? "" : r.getEntry().getTrainer().getDisplayName(), 22),
                ExcelColumn.of("Time", RaceResult::getFinishTimeText, 11),
                ExcelColumn.of("Disqualified", RaceResult::getDisqualified, 12),
                ExcelColumn.of("Official At (UTC)", RaceResult::getOfficialAt, 18),
                ExcelColumn.of("Steward Notes", RaceResult::getStewardNotes, 50));
        excel.export(response, "race-results", "Race Results", columns,
                resultService.export(new ResultFilter(q, from, to, officialOnly), pageable.getSort()));
    }
}

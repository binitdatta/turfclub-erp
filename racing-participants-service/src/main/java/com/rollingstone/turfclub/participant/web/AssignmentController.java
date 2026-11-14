package com.rollingstone.turfclub.participant.web;

import java.io.IOException;
import java.time.LocalDate;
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
import com.rollingstone.turfclub.participant.domain.HorseTrainerAssignment;
import com.rollingstone.turfclub.participant.form.AssignmentForm;
import com.rollingstone.turfclub.participant.service.LicenceService;
import com.rollingstone.turfclub.participant.service.TrainerAssignmentService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Trainer assignments: grid, assign / change trainer, end an assignment. */
@Controller
@RequestMapping("/trainer-assignments")
public class AssignmentController {

    private final TrainerAssignmentService service;
    private final ExcelExporter excel;

    public AssignmentController(TrainerAssignmentService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "current", required = false, defaultValue = "true") Boolean current,
                       @PageableDefault(size = 25, sort = "horse.registeredName") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, current, pageable));
        model.addAttribute("q", q);
        model.addAttribute("current", current);
        model.addAttribute("today", LicenceService.todayUtc());
        return "participant/assignments/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "current", required = false, defaultValue = "true") Boolean current,
                       @PageableDefault(sort = "horse.registeredName") Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<HorseTrainerAssignment>> columns = List.of(
                ExcelColumn.of("Registration No", (HorseTrainerAssignment a) -> a.getHorse().getRegistrationNo(), 16),
                ExcelColumn.of("Horse", (HorseTrainerAssignment a) -> a.getHorse().getRegisteredName(), 26),
                ExcelColumn.of("Horse Status", (HorseTrainerAssignment a) -> a.getHorse().getStatus(), 12),
                ExcelColumn.of("Trainer", (HorseTrainerAssignment a) -> a.getTrainer().getDisplayName(), 26),
                ExcelColumn.of("Trainer Ref", (HorseTrainerAssignment a) -> a.getTrainer().getExternalRef(), 12),
                ExcelColumn.of("Start Date", HorseTrainerAssignment::getStartDate, 12),
                ExcelColumn.of("End Date", HorseTrainerAssignment::getEndDate, 12),
                ExcelColumn.of("Updated By", HorseTrainerAssignment::getUpdatedBy, 16));
        excel.export(response, "trainer-assignments", "Trainer Assignments", columns, service.export(q, current, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "horseId", required = false) Long horseId,
                         @RequestParam(name = "trainerId", required = false) Long trainerId, Model model) {
        AssignmentForm form = new AssignmentForm();
        form.setHorseId(horseId);
        form.setTrainerPartyId(trainerId);
        form.setStartDate(LicenceService.todayUtc());
        return form(form, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") AssignmentForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, model);
        }
        try {
            TrainerAssignmentService.AssignResult result = service.assign(form);
            HorseTrainerAssignment created = result.assignment();
            String message = created.getTrainer().getDisplayName() + " now trains " + created.getHorse().getLabel()
                    + " from " + created.getStartDate();
            if (result.ended() != null) {
                message += " (" + result.ended().getTrainer().getDisplayName() + " ended " + result.ended().getEndDate() + ")";
            }
            redirect.addFlashAttribute("success", message);
            return "redirect:/trainer-assignments";
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, model);
        }
    }

    @PostMapping("/{id}/end")
    public String end(@PathVariable("id") Long id,
                      @RequestParam(name = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                      @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            HorseTrainerAssignment assignment = service.end(id, endDate, versionNo);
            redirect.addFlashAttribute("success", "Assignment of " + assignment.getHorse().getRegisteredName() + " to "
                    + assignment.getTrainer().getDisplayName() + " ends " + assignment.getEndDate());
        } catch (DataAccessException | IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/trainer-assignments";
    }

    private String form(AssignmentForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("history", form.getHorseId() == null ? List.of() : service.history(form.getHorseId()));
        return "participant/assignments/form";
    }
}

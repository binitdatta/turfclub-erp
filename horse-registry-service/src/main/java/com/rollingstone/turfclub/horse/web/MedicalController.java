package com.rollingstone.turfclub.horse.web;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseMedicalRecord;
import com.rollingstone.turfclub.horse.form.MedicalRecordForm;
import com.rollingstone.turfclub.horse.service.HorseService;
import com.rollingstone.turfclub.horse.service.MedicalService;
import com.rollingstone.turfclub.horse.service.MedicalService.MedicalFilter;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Medical records per horse, and the medical register with the "withdrawn now" view. */
@Controller
public class MedicalController {

    private final MedicalService service;
    private final HorseService horseService;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public MedicalController(MedicalService service, HorseService horseService, RefDataService ref, ExcelExporter excel) {
        this.service = service;
        this.horseService = horseService;
        this.ref = ref;
        this.excel = excel;
    }

    @GetMapping("/horses/{id}/medical/new")
    public String create(@PathVariable("id") Long id, Model model) {
        return form(horseService.get(id), new MedicalRecordForm(), null, model);
    }

    @GetMapping("/horses/{id}/medical/{recordId}")
    public String edit(@PathVariable("id") Long id, @PathVariable("recordId") Long recordId, Model model) {
        HorseMedicalRecord record = service.get(id, recordId);
        return form(horseService.get(id), MedicalRecordForm.from(record), record, model);
    }

    @PostMapping("/horses/{id}/medical/save")
    public String save(@PathVariable("id") Long id, @Valid @ModelAttribute("form") MedicalRecordForm form,
                       BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(horseService.get(id), form, form.getId() == null ? null : service.get(id, form.getId()), model);
        }
        try {
            HorseMedicalRecord saved = service.save(id, form);
            redirect.addFlashAttribute("success", "Medical record " + ref.label("MEDICAL_RECORD_TYPE", saved.getRecordType())
                    + " of " + saved.getRecordedOn() + " saved"
                    + (saved.isWithdrawnAt(HorseService.nowUtc()) ? " - horse withdrawn until " + saved.getWithdrawalUntil() + " UTC" : ""));
            return "redirect:/horses/" + id + "?tab=medical";
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(horseService.get(id), form, form.getId() == null ? null : service.get(id, form.getId()), model);
        }
    }

    @PostMapping("/horses/{id}/medical/{recordId}/clear")
    public String clear(@PathVariable("id") Long id, @PathVariable("recordId") Long recordId,
                        @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            service.clearWithdrawal(id, recordId, versionNo);
            redirect.addFlashAttribute("success", "Withdrawal ended - cleared to race.");
        } catch (DataAccessException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/horses/" + id + "?tab=medical";
    }

    @GetMapping("/medical")
    public String register(@RequestParam(name = "q", required = false) String q,
                           @RequestParam(name = "recordType", required = false) String recordType,
                           @RequestParam(name = "withdrawn", required = false) Boolean withdrawn,
                           @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                           @PageableDefault(size = 25, sort = "recordedOn", direction = org.springframework.data.domain.Sort.Direction.DESC) Pageable pageable,
                           Model model) {
        MedicalFilter filter = new MedicalFilter(q, recordType, withdrawn, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("now", HorseService.nowUtc());
        return "horse/medical/list";
    }

    @GetMapping("/medical/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "recordType", required = false) String recordType,
                       @RequestParam(name = "withdrawn", required = false) Boolean withdrawn,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "recordedOn", direction = org.springframework.data.domain.Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        LocalDateTime now = HorseService.nowUtc();
        List<ExcelColumn<HorseMedicalRecord>> columns = List.of(
                ExcelColumn.of("Registration No", (HorseMedicalRecord m) -> m.getHorse().getRegistrationNo(), 16),
                ExcelColumn.of("Horse", (HorseMedicalRecord m) -> m.getHorse().getRegisteredName(), 26),
                ExcelColumn.of("Recorded On", HorseMedicalRecord::getRecordedOn, 12),
                ExcelColumn.of("Record Type", (HorseMedicalRecord m) -> ref.label("MEDICAL_RECORD_TYPE", m.getRecordType()), 18),
                ExcelColumn.of("Veterinarian", (HorseMedicalRecord m) -> m.getVeterinarian() == null ? "" : m.getVeterinarian().getLabel(), 28),
                ExcelColumn.of("Withdrawal Until (UTC)", HorseMedicalRecord::getWithdrawalUntil, 20),
                ExcelColumn.of("Withdrawn Now", (HorseMedicalRecord m) -> m.isWithdrawnAt(now), 12),
                ExcelColumn.of("Notes", HorseMedicalRecord::getNotes, 60),
                ExcelColumn.of("Recorded By", HorseMedicalRecord::getCreatedBy, 16));
        excel.export(response, "horse-medical-records", "Medical Records", columns,
                service.export(new MedicalFilter(q, recordType, withdrawn, from, to), pageable.getSort()));
    }

    private String form(Horse horse, MedicalRecordForm form, HorseMedicalRecord record, Model model) {
        model.addAttribute("horse", horse);
        model.addAttribute("form", form);
        model.addAttribute("record", record);
        return "horse/medical/form";
    }
}

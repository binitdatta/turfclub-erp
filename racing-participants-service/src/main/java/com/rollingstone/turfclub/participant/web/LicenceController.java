package com.rollingstone.turfclub.participant.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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
import com.rollingstone.turfclub.participant.domain.LicenceStatus;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.domain.ParticipantLicense;
import com.rollingstone.turfclub.participant.form.LicenceForm;
import com.rollingstone.turfclub.participant.service.LicenceService;
import com.rollingstone.turfclub.participant.service.LicenceService.LicenceFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * Licences. /jockeys, /trainers, /owners and /officials are the same grid with the type fixed;
 * /licences shows every type; /expiring-licences lists ACTIVE licences ending soon.
 */
@Controller
public class LicenceController {

    private final LicenceService service;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public LicenceController(LicenceService service, RefDataService ref, ExcelExporter excel) {
        this.service = service;
        this.ref = ref;
        this.excel = excel;
    }

    @GetMapping({"/licences", "/jockeys", "/trainers", "/owners", "/officials"})
    public String list(HttpServletRequest request,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "type", required = false) String type,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "authority", required = false) String authority,
                       @PageableDefault(size = 25, sort = "party.displayName") Pageable pageable, Model model) {
        LicenceType fixed = typeOfPath(request.getServletPath());
        LicenceFilter filter = new LicenceFilter(q, fixed != null ? fixed.name() : type, status, authority, null);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("fixedType", fixed);
        model.addAttribute("basePath", request.getServletPath());
        model.addAttribute("types", LicenceType.values());
        model.addAttribute("statuses", LicenceStatus.values());
        model.addAttribute("today", LicenceService.todayUtc());
        model.addAttribute("expiringDays", service.expiringDays());
        return "participant/licences/list";
    }

    @GetMapping({"/licences/export", "/jockeys/export", "/trainers/export", "/owners/export", "/officials/export"})
    public void export(HttpServletRequest request,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "type", required = false) String type,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "authority", required = false) String authority,
                       @RequestParam(name = "expiring", required = false) Integer expiring,
                       @PageableDefault(sort = "party.displayName") Pageable pageable,
                       HttpServletResponse response) throws IOException {
        LicenceType fixed = typeOfPath(request.getServletPath().replace("/export", ""));
        LicenceFilter filter = new LicenceFilter(q, fixed != null ? fixed.name() : type, status, authority, expiring);
        LocalDate today = LicenceService.todayUtc();
        List<ExcelColumn<ParticipantLicense>> columns = List.of(
                ExcelColumn.of("Holder", (ParticipantLicense l) -> l.getParty().getDisplayName(), 28),
                ExcelColumn.of("Holder Ref", (ParticipantLicense l) -> l.getParty().getExternalRef(), 12),
                ExcelColumn.of("Type", ParticipantLicense::getLicenseType, 10),
                ExcelColumn.of("Licence No", ParticipantLicense::getLicenseNo, 18),
                ExcelColumn.of("Issuing Authority", (ParticipantLicense l) -> ref.label("ISSUING_AUTHORITY", l.getIssuingAuthority()), 26),
                ExcelColumn.of("Valid From", ParticipantLicense::getValidFrom, 12),
                ExcelColumn.of("Valid To", ParticipantLicense::getValidTo, 12),
                ExcelColumn.of("Days Left", (ParticipantLicense l) -> l.daysLeft(today), 10),
                ExcelColumn.of("Status", ParticipantLicense::getStatus, 11),
                ExcelColumn.of("Updated By", ParticipantLicense::getUpdatedBy, 16),
                ExcelColumn.of("Updated At", ParticipantLicense::getUpdatedAt, 18));
        String name = fixed != null ? fixed.getPlural().toLowerCase() : (expiring != null ? "expiring-licences" : "licences");
        excel.export(response, name, fixed != null ? fixed.getPlural() + " - Licences" : "Participant Licences", columns,
                service.export(filter, pageable.getSort()));
    }

    @GetMapping("/expiring-licences")
    public String expiring(@RequestParam(name = "days", required = false) Integer days,
                           @PageableDefault(size = 50, sort = "validTo") Pageable pageable, Model model) {
        int window = days == null ? service.expiringDays() : Math.max(1, Math.min(days, 365));
        model.addAttribute("page", service.search(new LicenceFilter(null, null, null, null, window), pageable));
        model.addAttribute("days", window);
        model.addAttribute("today", LicenceService.todayUtc());
        return "participant/licences/expiring";
    }

    @PostMapping("/licences/expire-run")
    public String runExpiry(RedirectAttributes redirect) {
        int count = service.expireDue();
        redirect.addFlashAttribute("success", count == 0 ? "No licences were due for expiry."
                : count + " licence(s) past their valid-to date marked EXPIRED.");
        return "redirect:/expiring-licences";
    }

    @GetMapping("/licences/new")
    public String create(@RequestParam(name = "type", required = false) String type,
                         @RequestParam(name = "partyId", required = false) Long partyId,
                         @RequestParam(name = "renewOf", required = false) Long renewOf, Model model) {
        LicenceForm form = new LicenceForm();
        LocalDate today = LicenceService.todayUtc();
        form.setValidFrom(today);
        form.setValidTo(today.plusYears(1).minusDays(1));
        form.setPartyId(partyId);
        LicenceType licenceType = LicenceType.parse(type);
        if (licenceType != null) {
            form.setLicenseType(licenceType.name());
        }
        if (renewOf != null) {
            ParticipantLicense previous = service.get(renewOf);
            form.setPartyId(previous.getParty().getId());
            form.setLicenseType(previous.getLicenseType());
            form.setIssuingAuthority(previous.getIssuingAuthority());
            LocalDate from = previous.getValidTo().plusDays(1);
            form.setValidFrom(from.isBefore(today) ? today : from);
            form.setValidTo(form.getValidFrom().plusYears(1).minusDays(1));
        }
        return form(form, null, model);
    }

    @GetMapping("/licences/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        ParticipantLicense licence = service.get(id);
        return form(LicenceForm.from(licence), licence, model);
    }

    @PostMapping("/licences/save")
    public String save(@Valid @ModelAttribute("form") LicenceForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            LicenceService.LicenceResult result = service.save(form);
            ParticipantLicense saved = result.licence();
            String message = saved.typeEnum().getLabel() + " licence " + saved.getLicenseNo() + " for "
                    + saved.getParty().getDisplayName() + " saved (" + saved.getStatus() + ")";
            if (result.feeMessage() != null) {
                message += ". " + result.feeMessage();
            }
            redirect.addFlashAttribute("success", message);
            return "redirect:/licences/" + saved.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    @PostMapping("/licences/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            ParticipantLicense licence = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Licence " + licence.getLicenseNo() + " is now " + licence.getStatus());
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/licences/" + id;
    }

    private String form(LicenceForm form, ParticipantLicense licence, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("licence", licence);
        model.addAttribute("types", LicenceType.values());
        model.addAttribute("today", LicenceService.todayUtc());
        return "participant/licences/form";
    }

    private static LicenceType typeOfPath(String path) {
        for (LicenceType type : LicenceType.values()) {
            if (type.getPath().equals(path)) {
                return type;
            }
        }
        return null;
    }
}

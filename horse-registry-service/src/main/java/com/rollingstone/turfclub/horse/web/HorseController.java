package com.rollingstone.turfclub.horse.web;

import java.io.IOException;
import java.util.List;
import java.util.Set;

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;
import com.rollingstone.turfclub.horse.domain.HorseSex;
import com.rollingstone.turfclub.horse.domain.HorseStatus;
import com.rollingstone.turfclub.horse.form.DocumentUploadForm;
import com.rollingstone.turfclub.horse.form.HorseForm;
import com.rollingstone.turfclub.horse.service.DocumentService;
import com.rollingstone.turfclub.horse.service.EligibilityService;
import com.rollingstone.turfclub.horse.service.HorseFilter;
import com.rollingstone.turfclub.horse.service.HorseService;
import com.rollingstone.turfclub.horse.service.MedicalService;
import com.rollingstone.turfclub.horse.service.OwnershipService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Horse register: grid, registration form, horse record (tabs), status lifecycle, pedigree. */
@Controller
@RequestMapping("/horses")
public class HorseController {

    private final HorseService service;
    private final OwnershipService ownershipService;
    private final DocumentService documentService;
    private final MedicalService medicalService;
    private final EligibilityService eligibilityService;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public HorseController(HorseService service, OwnershipService ownershipService, DocumentService documentService,
                           MedicalService medicalService, EligibilityService eligibilityService, RefDataService ref,
                           ExcelExporter excel) {
        this.service = service;
        this.ownershipService = ownershipService;
        this.documentService = documentService;
        this.medicalService = medicalService;
        this.eligibilityService = eligibilityService;
        this.ref = ref;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "sex", required = false) String sex,
                       @RequestParam(name = "breed", required = false) String breed,
                       @RequestParam(name = "withdrawn", required = false) Boolean withdrawn,
                       @PageableDefault(size = 25, sort = "registeredName") Pageable pageable, Model model) {
        HorseFilter filter = new HorseFilter(q, status, sex, breed, withdrawn);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("withdrawnIds", service.withdrawnNow());
        model.addAttribute("sexes", HorseSex.values());
        model.addAttribute("statuses", HorseStatus.values());
        return "horse/horses/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "sex", required = false) String sex,
                       @RequestParam(name = "breed", required = false) String breed,
                       @RequestParam(name = "withdrawn", required = false) Boolean withdrawn,
                       @PageableDefault(sort = "registeredName") Pageable pageable,
                       HttpServletResponse response) throws IOException {
        Set<Long> withdrawnIds = service.withdrawnNow();
        List<ExcelColumn<Horse>> columns = List.of(
                ExcelColumn.of("Registration No", Horse::getRegistrationNo, 16),
                ExcelColumn.of("Registered Name", Horse::getRegisteredName, 28),
                ExcelColumn.of("Foaled", Horse::getBirthDate, 12),
                ExcelColumn.of("Sex", Horse::getSex, 10),
                ExcelColumn.of("Breed", (Horse h) -> ref.label("HORSE_BREED", h.getBreed()), 18),
                ExcelColumn.of("Colour", (Horse h) -> ref.label("HORSE_COLOR", h.getColor()), 12),
                ExcelColumn.of("Country", Horse::getCountryOfBirth, 9),
                ExcelColumn.of("Sire", (Horse h) -> h.getSire() == null ? "" : h.getSire().getLabel(), 30),
                ExcelColumn.of("Dam", (Horse h) -> h.getDam() == null ? "" : h.getDam().getLabel(), 30),
                ExcelColumn.of("Status", Horse::getStatus, 11),
                ExcelColumn.of("Withdrawn", (Horse h) -> withdrawnIds.contains(h.getId()), 11),
                ExcelColumn.of("Updated By", Horse::getUpdatedBy, 16),
                ExcelColumn.of("Updated At", Horse::getUpdatedAt, 18));
        excel.export(response, "horses", "Horse Register", columns,
                service.export(new HorseFilter(q, status, sex, breed, withdrawn), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        HorseForm form = new HorseForm();
        form.setBreed("THOROUGHBRED");
        return form(form, null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        Horse horse = service.get(id);
        return form(HorseForm.from(horse), horse, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") HorseForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            boolean created = form.getId() == null;
            Horse saved = service.save(form);
            redirect.addFlashAttribute("success", created
                    ? "Horse " + saved.getLabel() + " registered as PENDING - record its owners, then activate it."
                    : "Horse " + saved.getLabel() + " saved");
            return "redirect:/horses/" + saved.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, @RequestParam(name = "tab", defaultValue = "overview") String tab,
                       Model model) {
        Horse horse = service.get(id);
        List<HorseOwnership> owners = service.currentOwners(id);
        model.addAttribute("horse", horse);
        model.addAttribute("owners", owners);
        model.addAttribute("ownershipTotal", service.ownershipTotal(owners));
        model.addAttribute("ownershipComplete", service.ownershipTotal(owners).compareTo(new java.math.BigDecimal("100")) == 0);
        model.addAttribute("history", ownershipService.history(id));
        model.addAttribute("documents", documentService.ofHorse(id));
        model.addAttribute("medical", medicalService.ofHorse(id));
        model.addAttribute("offspring", service.offspring(id));
        model.addAttribute("withdrawnUntil", service.withdrawnUntil(id));
        model.addAttribute("eligibility", eligibilityService.check(id, null));
        model.addAttribute("nextStatuses", horse.statusEnum().allowedNext().stream().toList());
        model.addAttribute("uploadForm", new DocumentUploadForm());
        model.addAttribute("today", HorseService.todayUtc());
        model.addAttribute("now", HorseService.nowUtc());
        model.addAttribute("tab", tab);
        return "horse/horses/view";
    }

    @PostMapping("/{id}/status")
    public String changeStatus(@PathVariable("id") Long id, @RequestParam("status") String status,
                               @RequestParam(name = "versionNo", required = false) Long versionNo,
                               RedirectAttributes redirect) {
        try {
            HorseService.StatusChange change = service.changeStatus(id, status, versionNo);
            String message = change.horse().getLabel() + ": " + change.from() + " -> " + change.to();
            if (change.feeMessage() != null) {
                message += ". " + change.feeMessage();
            }
            redirect.addFlashAttribute("success", message);
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/horses/" + id;
    }

    @GetMapping("/{id}/pedigree")
    public String pedigree(@PathVariable("id") Long id, Model model) {
        model.addAttribute("horse", service.get(id));
        model.addAttribute("tree", service.pedigree(id));
        model.addAttribute("offspring", service.offspring(id));
        return "horse/horses/pedigree";
    }

    private String form(HorseForm form, Horse horse, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("horse", horse);
        model.addAttribute("sexes", HorseSex.values());
        return "horse/horses/form";
    }
}

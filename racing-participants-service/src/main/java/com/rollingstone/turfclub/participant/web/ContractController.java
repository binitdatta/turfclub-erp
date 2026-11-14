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
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.participant.domain.JockeyContract;
import com.rollingstone.turfclub.participant.form.ContractForm;
import com.rollingstone.turfclub.participant.service.JockeyContractService;
import com.rollingstone.turfclub.participant.service.JockeyContractService.ContractFilter;
import com.rollingstone.turfclub.participant.service.LicenceService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Jockey contracts: grid, new contract (accrues the base fee), end a contract. */
@Controller
@RequestMapping("/jockey-contracts")
public class ContractController {

    private final JockeyContractService service;
    private final LookupService lookups;
    private final ExcelExporter excel;

    public ContractController(JockeyContractService service, LookupService lookups, ExcelExporter excel) {
        this.service = service;
        this.lookups = lookups;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "current", required = false) Boolean current,
                       @PageableDefault(size = 25, sort = "startDate", direction = org.springframework.data.domain.Sort.Direction.DESC) Pageable pageable,
                       Model model) {
        ContractFilter filter = new ContractFilter(q, entityId, current);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("today", LicenceService.todayUtc());
        return "participant/contracts/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "current", required = false) Boolean current,
                       @PageableDefault(sort = "startDate", direction = org.springframework.data.domain.Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<JockeyContract>> columns = List.of(
                ExcelColumn.of("Reference", JockeyContract::getReference, 10),
                ExcelColumn.of("Jockey", (JockeyContract c) -> c.getJockey().getDisplayName(), 26),
                ExcelColumn.of("Jockey Ref", (JockeyContract c) -> c.getJockey().getExternalRef(), 12),
                ExcelColumn.of("Entity", (JockeyContract c) -> c.getEntity().getCode(), 10),
                ExcelColumn.of("Start Date", JockeyContract::getStartDate, 12),
                ExcelColumn.of("End Date", JockeyContract::getEndDate, 12),
                ExcelColumn.of("Base Fee", JockeyContract::getBaseFee, 14),
                ExcelColumn.of("Currency", JockeyContract::getCurrency, 9),
                ExcelColumn.of("Created By", JockeyContract::getCreatedBy, 16),
                ExcelColumn.of("Created At", JockeyContract::getCreatedAt, 18));
        excel.export(response, "jockey-contracts", "Jockey Contracts", columns,
                service.export(new ContractFilter(q, entityId, current), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "jockeyId", required = false) Long jockeyId, Model model) {
        ContractForm form = new ContractForm();
        LegalEntityRef entity = lookups.defaultEntity();
        form.setJockeyPartyId(jockeyId);
        form.setEntityId(entity.getId());
        form.setCurrency(entity.getBaseCurrency());
        form.setStartDate(LicenceService.todayUtc());
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        JockeyContract contract = service.get(id);
        return form(ContractForm.from(contract), contract, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") ContractForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (form.getId() != null) {
            redirect.addFlashAttribute("error", "A saved contract cannot be edited - use End contract.");
            return "redirect:/jockey-contracts/" + form.getId();
        }
        if (binding.hasErrors()) {
            return form(form, null, model);
        }
        try {
            JockeyContractService.ContractResult result = service.create(form);
            JockeyContract saved = result.contract();
            String message = "Contract " + saved.getReference() + " for " + saved.getJockey().getDisplayName() + " created";
            if (result.feeMessage() != null) {
                message += ". " + result.feeMessage();
            }
            redirect.addFlashAttribute("success", message);
            return "redirect:/jockey-contracts/" + saved.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, null, model);
        }
    }

    @PostMapping("/{id}/end")
    public String end(@PathVariable("id") Long id,
                      @RequestParam(name = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                      @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            JockeyContract contract = service.end(id, endDate, versionNo);
            redirect.addFlashAttribute("success", "Contract " + contract.getReference() + " ends " + contract.getEndDate());
        } catch (DataAccessException | IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/jockey-contracts/" + id;
    }

    private String form(ContractForm form, JockeyContract contract, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("contract", contract);
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("today", LicenceService.todayUtc());
        return "participant/contracts/form";
    }
}

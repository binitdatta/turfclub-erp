package com.rollingstone.turfclub.core.web;

import java.io.IOException;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.core.domain.Party;
import com.rollingstone.turfclub.core.domain.PartyAddress;
import com.rollingstone.turfclub.core.domain.PartyStatus;
import com.rollingstone.turfclub.core.domain.PartyType;
import com.rollingstone.turfclub.core.form.PartyAddressForm;
import com.rollingstone.turfclub.core.form.PartyForm;
import com.rollingstone.turfclub.core.service.PartyService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Parties (people & organisations) with their addresses as a child grid. */
@Controller
@RequestMapping("/parties")
public class PartyController {

    private final PartyService service;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public PartyController(PartyService service, RefDataService ref, ExcelExporter excel) {
        this.service = service;
        this.ref = ref;
        this.excel = excel;
    }

    @ModelAttribute("partyTypes")
    public PartyType[] partyTypes() {
        return PartyType.values();
    }

    @ModelAttribute("partyStatuses")
    public PartyStatus[] partyStatuses() {
        return PartyStatus.values();
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "type", required = false) PartyType type,
                       @RequestParam(name = "status", required = false) PartyStatus status,
                       @PageableDefault(size = 20, sort = "displayName") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, type, status, pageable));
        model.addAttribute("q", q);
        model.addAttribute("type", type);
        model.addAttribute("status", status);
        return "core/parties/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "type", required = false) PartyType type,
                       @RequestParam(name = "status", required = false) PartyStatus status,
                       @PageableDefault(sort = "displayName") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<Party>> columns = List.of(
                ExcelColumn.of("Id", Party::getId, 8),
                ExcelColumn.of("Type", Party::getPartyType, 14),
                ExcelColumn.of("Display Name", Party::getDisplayName, 36),
                ExcelColumn.of("External Ref", Party::getExternalRef, 16),
                ExcelColumn.of("Email", Party::getEmail, 32),
                ExcelColumn.of("Phone", Party::getPhone, 18),
                ExcelColumn.of("Status", Party::getStatus, 10),
                ExcelColumn.of("Updated At", Party::getUpdatedAt, 20));
        excel.export(response, "parties", "Parties", columns, service.export(q, type, status, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        return form(new PartyForm(), null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        Party party = service.get(id);
        return form(PartyForm.from(party), party, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") PartyForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            Party saved = service.save(form);
            redirect.addFlashAttribute("success", "Party " + saved.getDisplayName() + " saved");
            return "redirect:/parties/" + saved.getId();
        } catch (DataAccessException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    // ------------------------------------------------------------------ addresses
    @GetMapping("/{id}/addresses/new")
    public String newAddress(@PathVariable("id") Long id, Model model) {
        PartyAddressForm form = new PartyAddressForm();
        form.setCountryCode("US");
        form.setPrimaryAddress(service.addresses(id).isEmpty());
        return addressForm(service.get(id), form, model);
    }

    @GetMapping("/{id}/addresses/{addressId}")
    public String editAddress(@PathVariable("id") Long id, @PathVariable("addressId") Long addressId, Model model) {
        return addressForm(service.get(id), PartyAddressForm.from(service.address(id, addressId)), model);
    }

    @PostMapping("/{id}/addresses/save")
    public String saveAddress(@PathVariable("id") Long id, @Valid @ModelAttribute("form") PartyAddressForm form,
                              BindingResult binding, Model model, RedirectAttributes redirect) {
        if (form.getAddressType() != null && !ref.isValidKey("ADDRESS_TYPE", form.getAddressType())) {
            binding.rejectValue("addressType", "ref", "Choose an address type from the list");
        }
        if (form.getCountryCode() != null && !ref.isValidKey("COUNTRY", form.getCountryCode())) {
            binding.rejectValue("countryCode", "ref", "Choose a country from the COUNTRY reference list");
        }
        if (binding.hasErrors()) {
            return addressForm(service.get(id), form, model);
        }
        try {
            service.saveAddress(id, form);
            redirect.addFlashAttribute("success", "Address saved");
            return "redirect:/parties/" + id + "#addresses";
        } catch (DataAccessException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return addressForm(service.get(id), form, model);
        }
    }

    @PostMapping("/{id}/addresses/{addressId}/delete")
    public String deleteAddress(@PathVariable("id") Long id, @PathVariable("addressId") Long addressId,
                                RedirectAttributes redirect) {
        try {
            service.deleteAddress(id, addressId);
            redirect.addFlashAttribute("success", "Address deleted");
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/parties/" + id + "#addresses";
    }

    private String form(PartyForm form, Party party, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("party", party);
        List<PartyAddress> addresses = party == null ? List.of() : service.addresses(party.getId());
        model.addAttribute("addresses", addresses);
        return "core/parties/form";
    }

    private String addressForm(Party party, PartyAddressForm form, Model model) {
        model.addAttribute("party", party);
        model.addAttribute("form", form);
        return "core/parties/address-form";
    }
}

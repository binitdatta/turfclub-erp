package com.rollingstone.turfclub.membership.web;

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
import com.rollingstone.turfclub.membership.domain.ClubMember;
import com.rollingstone.turfclub.membership.domain.MemberStatus;
import com.rollingstone.turfclub.membership.form.ApplicationForm;
import com.rollingstone.turfclub.membership.form.DependentForm;
import com.rollingstone.turfclub.membership.service.MemberService;
import com.rollingstone.turfclub.membership.service.MemberService.MemberFilter;
import com.rollingstone.turfclub.membership.service.MembershipSettings;
import com.rollingstone.turfclub.membership.service.PlanService;
import com.rollingstone.turfclub.membership.service.RenewalService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Members: register with export, application, member page (status, plan, dependents, renewals). */
@Controller
@RequestMapping("/members")
public class MemberController {

    private final MemberService service;
    private final PlanService planService;
    private final RenewalService renewalService;
    private final MembershipSettings settings;
    private final RefDataService refData;
    private final ExcelExporter excel;

    public MemberController(MemberService service, PlanService planService, RenewalService renewalService,
                            MembershipSettings settings, RefDataService refData, ExcelExporter excel) {
        this.service = service;
        this.planService = planService;
        this.renewalService = renewalService;
        this.settings = settings;
        this.refData = refData;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "planId", required = false) Long planId,
                       @PageableDefault(size = 25, sort = "memberNumber") Pageable pageable, Model model) {
        MemberFilter filter = new MemberFilter(q, status, planId);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("plans", planService.all());
        model.addAttribute("statuses", MemberStatus.values());
        return "membership/members/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "planId", required = false) Long planId,
                       @PageableDefault(sort = "memberNumber") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<ClubMember>> columns = List.of(
                ExcelColumn.of("Member No", ClubMember::getMemberNumber, 18),
                ExcelColumn.of("Name", (ClubMember m) -> m.getParty().getDisplayName(), 28),
                ExcelColumn.of("Party Ref", (ClubMember m) -> m.getParty().getExternalRef(), 12),
                ExcelColumn.of("Email", (ClubMember m) -> m.getParty().getEmail(), 28),
                ExcelColumn.of("Plan", (ClubMember m) -> m.getPlan().getCode(), 10),
                ExcelColumn.of("Joined", ClubMember::getJoinedOn, 12),
                ExcelColumn.of("Expires", ClubMember::getExpiresOn, 12),
                ExcelColumn.of("Status", ClubMember::getStatus, 11),
                ExcelColumn.of("Updated By", ClubMember::getUpdatedBy, 16));
        excel.export(response, "club-members", "Club Members", columns,
                service.export(new MemberFilter(q, status, planId), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        ApplicationForm form = new ApplicationForm();
        form.setJoinedOn(settings.today());
        return applicationForm(form, model);
    }

    @PostMapping
    public String apply(@Valid @ModelAttribute("form") ApplicationForm form, BindingResult binding, Model model,
                        RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return applicationForm(form, model);
        }
        try {
            ClubMember member = service.apply(form);
            redirect.addFlashAttribute("success", "Application " + member.getMemberNumber() + " recorded - activate it to invoice the first year.");
            return "redirect:/members/" + member.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return applicationForm(form, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        ClubMember member = service.get(id);
        model.addAttribute("member", member);
        model.addAttribute("dependents", service.dependents(id));
        model.addAttribute("renewals", renewalService.ofMember(id));
        model.addAttribute("plans", planService.all());
        model.addAttribute("relationships", refData.options(MemberService.RELATIONSHIP_DOMAIN));
        model.addAttribute("dependentForm", new DependentForm());
        model.addAttribute("today", settings.today());
        return "membership/members/view";
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         @RequestParam(name = "planId", required = false) Long planId, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "ACTIVATE" -> {
                    ClubMember m = service.activate(id, versionNo);
                    redirect.addFlashAttribute("success", "Membership ACTIVE until " + m.getExpiresOn() + "; first year "
                            + m.getPlan().getAnnualFee() + " " + m.getPlan().getCurrency() + " invoiced (MEMBERSHIP_FEE).");
                }
                case "SUSPEND" -> {
                    service.suspend(id, versionNo);
                    redirect.addFlashAttribute("success", "Membership suspended - bookings and charges are refused.");
                }
                case "REINSTATE" -> {
                    ClubMember m = service.reinstate(id, versionNo);
                    redirect.addFlashAttribute("success", "Membership reinstated (" + m.getStatus() + ").");
                }
                case "CANCEL" -> {
                    service.cancel(id, versionNo);
                    redirect.addFlashAttribute("success", "Membership cancelled.");
                }
                case "PLAN" -> {
                    ClubMember m = service.changePlan(id, versionNo, planId);
                    redirect.addFlashAttribute("success", "Plan changed to " + m.getPlan().getLabel() + " - applies from the next renewal.");
                }
                case "RENEW" -> {
                    var r = renewalService.renewNow(id);
                    redirect.addFlashAttribute("success", "Renewal " + r.getPeriodStart() + " - " + r.getPeriodEnd() + " raised (DUE).");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/members/" + id;
    }

    @PostMapping("/{id}/dependents")
    public String addDependent(@PathVariable("id") Long id, @Valid @ModelAttribute("dependentForm") DependentForm form,
                               BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the dependent and the relationship.");
            return "redirect:/members/" + id;
        }
        try {
            var d = service.addDependent(id, form);
            redirect.addFlashAttribute("success", d.getDependent().getDisplayName() + " added as " + d.getRelationship() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/members/" + id;
    }

    @PostMapping("/{id}/dependents/{dependentId}/end")
    public String endDependent(@PathVariable("id") Long id, @PathVariable("dependentId") Long dependentId,
                               @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            service.endDependent(dependentId, versionNo);
            redirect.addFlashAttribute("success", "Dependent access ended.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/members/" + id;
    }

    @PostMapping("/expire")
    public String expireNow(RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("success", renewalService.expireNow() + " lapsed membership(s) set to EXPIRED.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/members";
    }

    private String applicationForm(ApplicationForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("plans", planService.all());
        return "membership/members/form";
    }
}

package com.rollingstone.turfclub.core.web;

import java.io.IOException;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.rollingstone.turfclub.common.identity.AppUser;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.core.domain.AppRole;
import com.rollingstone.turfclub.core.domain.Permission;
import com.rollingstone.turfclub.core.form.CodeDescriptionForm;
import com.rollingstone.turfclub.core.form.UserRoleForm;
import com.rollingstone.turfclub.core.service.LegalEntityService;
import com.rollingstone.turfclub.core.service.SecurityAdminService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * identity_security administration. Viewing needs TC_ADMIN or TC_AUDITOR; changes need TC_ADMIN.
 * Keycloak stays the authority for login and token roles - this is the application's own register.
 */
@Controller
@RequestMapping("/security")
@PreAuthorize("@access.isAuditorOrAdmin()")
public class SecurityAdminController {

    private final SecurityAdminService service;
    private final LegalEntityService legalEntityService;
    private final ExcelExporter excel;

    public SecurityAdminController(SecurityAdminService service, LegalEntityService legalEntityService, ExcelExporter excel) {
        this.service = service;
        this.legalEntityService = legalEntityService;
        this.excel = excel;
    }

    // ------------------------------------------------------------------ users
    @GetMapping("/users")
    public String users(@RequestParam(name = "q", required = false) String q,
                        @PageableDefault(size = 20, sort = "username") Pageable pageable, Model model) {
        model.addAttribute("page", service.users(q, pageable));
        model.addAttribute("q", q);
        return "core/security/users";
    }

    @GetMapping("/users/export")
    public void exportUsers(@RequestParam(name = "q", required = false) String q, HttpServletResponse response) throws IOException {
        List<ExcelColumn<AppUser>> columns = List.of(
                ExcelColumn.of("Username", AppUser::getUsername, 20),
                ExcelColumn.of("Keycloak Subject", AppUser::getExternalSubject, 40),
                ExcelColumn.of("Identity Provider", AppUser::getIdentityProvider, 16),
                ExcelColumn.of("Party Id", AppUser::getPartyId, 10),
                ExcelColumn.of("Enabled", AppUser::getEnabled, 10),
                ExcelColumn.of("Last Login (UTC)", AppUser::getLastLoginAt, 20));
        excel.export(response, "app-users", "Application Users", columns, service.allUsers(q));
    }

    @GetMapping("/users/{id}")
    public String user(@PathVariable("id") Long id, Model model) {
        model.addAttribute("user", service.user(id));
        model.addAttribute("assignments", service.userRoles(id));
        model.addAttribute("roles", service.roles());
        model.addAttribute("entities", legalEntityService.all());
        if (!model.containsAttribute("assignForm")) {
            model.addAttribute("assignForm", new UserRoleForm());
        }
        return "core/security/user";
    }

    @PostMapping("/users/{id}")
    @PreAuthorize("@access.isAdmin()")
    public String updateUser(@PathVariable("id") Long id, @RequestParam(name = "versionNo") Long versionNo,
                             @RequestParam(name = "partyId", required = false) Long partyId,
                             @RequestParam(name = "enabled", defaultValue = "false") boolean enabled,
                             RedirectAttributes redirect) {
        try {
            service.updateUser(id, versionNo, partyId, enabled);
            redirect.addFlashAttribute("success", "User updated");
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/security/users/" + id;
    }

    @PostMapping("/users/{id}/roles")
    @PreAuthorize("@access.isAdmin()")
    public String assignRole(@PathVariable("id") Long id, @Valid @ModelAttribute("assignForm") UserRoleForm form,
                             BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("org.springframework.validation.BindingResult.assignForm", binding);
            redirect.addFlashAttribute("assignForm", form);
            redirect.addFlashAttribute("error", "Role assignment not saved - check the highlighted fields");
            return "redirect:/security/users/" + id;
        }
        try {
            service.assignRole(id, form);
            redirect.addFlashAttribute("success", "Role assigned");
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/security/users/" + id;
    }

    @PostMapping("/users/{id}/roles/{assignmentId}/delete")
    @PreAuthorize("@access.isAdmin()")
    public String removeRole(@PathVariable("id") Long id, @PathVariable("assignmentId") Long assignmentId,
                             RedirectAttributes redirect) {
        service.removeAssignment(id, assignmentId);
        redirect.addFlashAttribute("success", "Role assignment removed");
        return "redirect:/security/users/" + id;
    }

    // ------------------------------------------------------------------ roles & permissions
    @GetMapping("/roles")
    public String roles(Model model) {
        model.addAttribute("roles", service.roles());
        model.addAttribute("permissions", service.permissions());
        model.addAttribute("matrix", service.matrix());
        return "core/security/roles";
    }

    @GetMapping("/roles/export")
    public void exportRoles(HttpServletResponse response) throws IOException {
        List<ExcelColumn<AppRole>> columns = List.of(
                ExcelColumn.of("Code", AppRole::getCode, 24),
                ExcelColumn.of("Description", AppRole::getDescription, 50),
                ExcelColumn.of("Updated By", AppRole::getUpdatedBy, 18),
                ExcelColumn.of("Updated At", AppRole::getUpdatedAt, 20));
        excel.export(response, "app-roles", "Application Roles", columns, service.roles());
    }

    @GetMapping("/roles/new")
    @PreAuthorize("@access.isAdmin()")
    public String newRole(Model model) {
        return codeForm(new CodeDescriptionForm(), "role", model);
    }

    @GetMapping("/roles/{id}")
    @PreAuthorize("@access.isAdmin()")
    public String editRole(@PathVariable("id") Long id, Model model) {
        AppRole role = service.role(id);
        CodeDescriptionForm form = new CodeDescriptionForm();
        form.setId(role.getId());
        form.setVersionNo(role.getVersionNo());
        form.setCode(role.getCode());
        form.setDescription(role.getDescription());
        return codeForm(form, "role", model);
    }

    @PostMapping("/roles/save")
    @PreAuthorize("@access.isAdmin()")
    public String saveRole(@Valid @ModelAttribute("form") CodeDescriptionForm form, BindingResult binding,
                           Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return codeForm(form, "role", model);
        }
        try {
            AppRole saved = service.saveRole(form);
            redirect.addFlashAttribute("success", "Role " + saved.getCode() + " saved");
            return "redirect:/security/roles";
        } catch (DataAccessException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return codeForm(form, "role", model);
        }
    }

    @GetMapping("/permissions/new")
    @PreAuthorize("@access.isAdmin()")
    public String newPermission(Model model) {
        return codeForm(new CodeDescriptionForm(), "permission", model);
    }

    @GetMapping("/permissions/{id}")
    @PreAuthorize("@access.isAdmin()")
    public String editPermission(@PathVariable("id") Long id, Model model) {
        Permission permission = service.permission(id);
        CodeDescriptionForm form = new CodeDescriptionForm();
        form.setId(permission.getId());
        form.setVersionNo(permission.getVersionNo());
        form.setCode(permission.getCode());
        form.setDescription(permission.getDescription());
        return codeForm(form, "permission", model);
    }

    @PostMapping("/permissions/save")
    @PreAuthorize("@access.isAdmin()")
    public String savePermission(@Valid @ModelAttribute("form") CodeDescriptionForm form, BindingResult binding,
                                 Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return codeForm(form, "permission", model);
        }
        try {
            Permission saved = service.savePermission(form);
            redirect.addFlashAttribute("success", "Permission " + saved.getCode() + " saved");
            return "redirect:/security/roles";
        } catch (DataAccessException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return codeForm(form, "permission", model);
        }
    }

    @PostMapping("/matrix/toggle")
    @PreAuthorize("@access.isAdmin()")
    public String toggle(@RequestParam(name = "roleId") Long roleId, @RequestParam(name = "permissionId") Long permissionId,
                         RedirectAttributes redirect) {
        boolean granted = service.toggle(roleId, permissionId);
        redirect.addFlashAttribute("success", granted ? "Permission granted" : "Permission revoked");
        return "redirect:/security/roles#matrix";
    }

    private String codeForm(CodeDescriptionForm form, String kind, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("kind", kind);
        return "core/security/code-form";
    }
}

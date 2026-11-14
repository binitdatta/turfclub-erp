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
import com.rollingstone.turfclub.core.domain.Employee;
import com.rollingstone.turfclub.core.form.EmployeeForm;
import com.rollingstone.turfclub.core.service.EmployeeService;
import com.rollingstone.turfclub.core.service.LegalEntityService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/employees")
public class EmployeeController {

    private final EmployeeService service;
    private final LegalEntityService legalEntityService;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public EmployeeController(EmployeeService service, LegalEntityService legalEntityService,
                              RefDataService ref, ExcelExporter excel) {
        this.service = service;
        this.legalEntityService = legalEntityService;
        this.ref = ref;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "status", required = false) String status,
                       @PageableDefault(size = 20, sort = "employeeNo") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, entityId, status, pageable));
        model.addAttribute("q", q);
        model.addAttribute("entityId", entityId);
        model.addAttribute("status", status);
        model.addAttribute("entities", legalEntityService.all());
        return "core/employees/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "status", required = false) String status,
                       @PageableDefault(sort = "employeeNo") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<Employee>> columns = List.of(
                ExcelColumn.of("Employee No", Employee::getEmployeeNo, 14),
                ExcelColumn.of("Name", (Employee e) -> e.getParty().getDisplayName(), 32),
                ExcelColumn.of("Email", (Employee e) -> e.getParty().getEmail(), 30),
                ExcelColumn.of("Legal Entity", (Employee e) -> e.getEntity().getCode(), 14),
                ExcelColumn.of("Start Date", Employee::getStartDate, 14),
                ExcelColumn.of("End Date", Employee::getEndDate, 14),
                ExcelColumn.of("Status", Employee::getStatus, 12));
        excel.export(response, "employees", "Employees", columns, service.export(q, entityId, status, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        EmployeeForm form = new EmployeeForm();
        form.setStartDate(java.time.LocalDate.now());
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        Employee employee = service.get(id);
        return form(EmployeeForm.from(employee), employee, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") EmployeeForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (form.getStatus() != null && !ref.isValidKey("EMPLOYEE_STATUS", form.getStatus())) {
            binding.rejectValue("status", "ref", "Choose a status from the EMPLOYEE_STATUS reference list");
        }
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            Employee saved = service.save(form);
            redirect.addFlashAttribute("success", "Employee " + saved.getEmployeeNo() + " saved");
            return "redirect:/employees/" + saved.getId();
        } catch (DataAccessException | IllegalArgumentException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(EmployeeForm form, Employee employee, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("employee", employee);
        model.addAttribute("entities", legalEntityService.all());
        return "core/employees/form";
    }
}

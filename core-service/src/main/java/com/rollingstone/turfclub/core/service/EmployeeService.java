package com.rollingstone.turfclub.core.service;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.core.domain.Employee;
import com.rollingstone.turfclub.core.domain.Party;
import com.rollingstone.turfclub.core.domain.PartyType;
import com.rollingstone.turfclub.core.form.EmployeeForm;
import com.rollingstone.turfclub.core.repository.EmployeeRepository;

@Service
@Transactional(readOnly = true)
public class EmployeeService {

    private final EmployeeRepository repository;
    private final PartyService partyService;
    private final LegalEntityService legalEntityService;

    public EmployeeService(EmployeeRepository repository, PartyService partyService, LegalEntityService legalEntityService) {
        this.repository = repository;
        this.partyService = partyService;
        this.legalEntityService = legalEntityService;
    }

    public Page<Employee> search(String q, Long entityId, String status, Pageable pageable) {
        return repository.findAll(spec(q, entityId, status), pageable);
    }

    public List<Employee> export(String q, Long entityId, String status, Sort sort) {
        return repository.findAll(spec(q, entityId, status), sort);
    }

    public Employee get(Long id) {
        return repository.findWithRelations(id).orElseThrow(() -> new NotFoundException("Employee " + id));
    }

    @Transactional
    public Employee save(EmployeeForm form) {
        Employee employee = form.getId() == null ? new Employee() : get(form.getId());
        employee.assertVersion(form.getVersionNo());
        Party party = partyService.get(form.getPartyId());
        if (!PartyType.PERSON.name().equals(party.getPartyType())) {
            throw new IllegalArgumentException("Only a PERSON party can be an employee.");
        }
        employee.setParty(party);
        employee.setEntity(legalEntityService.get(form.getEntityId()));
        employee.setEmployeeNo(form.getEmployeeNo());
        employee.setStartDate(form.getStartDate());
        employee.setEndDate(form.getEndDate());
        employee.setStatus(form.getStatus());
        return repository.save(employee);
    }

    private Specification<Employee> spec(String q, Long entityId, String status) {
        return Specs.<Employee>all()
                .and(Specs.containsAny(q, "employeeNo", "party.displayName", "party.email"))
                .and(Specs.equal("entity.id", entityId))
                .and(Specs.equal("status", status));
    }
}

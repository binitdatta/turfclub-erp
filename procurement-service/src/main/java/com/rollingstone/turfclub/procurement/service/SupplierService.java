package com.rollingstone.turfclub.procurement.service;

import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.procurement.domain.Supplier;
import com.rollingstone.turfclub.procurement.domain.SupplierStatus;
import com.rollingstone.turfclub.procurement.form.SupplierForm;
import com.rollingstone.turfclub.procurement.repository.SupplierRepository;

import jakarta.persistence.EntityManager;

/** Suppliers: PENDING until vetted, ACTIVE (orders allowed), BLOCKED (no new orders). The party is fixed (trigger). */
@Service
@Transactional(readOnly = true)
public class SupplierService {

    public record SupplierFilter(String q, String status) {
    }

    private final SupplierRepository repository;
    private final EntityManager entityManager;

    public SupplierService(SupplierRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    public Page<Supplier> search(SupplierFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<Supplier> export(SupplierFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<Supplier> active() {
        return repository.findActive();
    }

    public Supplier get(Long id) {
        return repository.findWithParty(id).orElseThrow(() -> new NotFoundException("Supplier " + id));
    }

    public long countActive() {
        return repository.countActive();
    }

    @Transactional
    public Supplier save(SupplierForm form) {
        Supplier supplier;
        String code = form.getSupplierCode().trim().toUpperCase(Locale.ROOT);
        if (form.getId() == null) {
            PartyRef party = entityManager.find(PartyRef.class, form.getPartyId());
            if (party == null) {
                throw new IllegalArgumentException("Party " + form.getPartyId() + " does not exist.");
            }
            if (repository.countParty(party.getId()) > 0) {
                throw new IllegalArgumentException(party.getDisplayName() + " is already a supplier.");
            }
            supplier = new Supplier();
            supplier.setParty(party);
        } else {
            supplier = get(form.getId());
            supplier.assertVersion(form.getVersionNo());
            if (form.getPartyId() != null && !form.getPartyId().equals(supplier.getParty().getId())) {
                throw new IllegalArgumentException("The party of a supplier cannot be changed - create a new supplier.");
            }
        }
        if (!code.equals(supplier.getSupplierCode()) && repository.countCode(code) > 0) {
            throw new IllegalArgumentException("Supplier code " + code + " is already used.");
        }
        supplier.setSupplierCode(code);
        supplier.setPaymentTermsDays(form.getPaymentTermsDays().shortValue());
        supplier.setTaxIdentifier(form.getTaxIdentifier() == null || form.getTaxIdentifier().isBlank() ? null : form.getTaxIdentifier().trim());
        return repository.save(supplier);
    }

    /** ACTIVATE (PENDING / BLOCKED -> ACTIVE) or BLOCK (PENDING / ACTIVE -> BLOCKED). */
    @Transactional
    public Supplier changeStatus(Long id, String action, Long versionNo) {
        Supplier s = get(id);
        s.assertVersion(versionNo);
        switch (action) {
            case "ACTIVATE" -> {
                if (s.is(SupplierStatus.ACTIVE)) {
                    throw new IllegalStateException(s.getSupplierCode() + " is already ACTIVE.");
                }
                s.setStatus(SupplierStatus.ACTIVE.name());
            }
            case "BLOCK" -> {
                if (s.is(SupplierStatus.BLOCKED)) {
                    throw new IllegalStateException(s.getSupplierCode() + " is already BLOCKED.");
                }
                s.setStatus(SupplierStatus.BLOCKED.name());
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return repository.save(s);
    }

    private Specification<Supplier> spec(SupplierFilter f) {
        return Specs.<Supplier>all()
                .and(Specs.containsAny(f.q(), "supplierCode", "party.displayName", "taxIdentifier"))
                .and(Specs.equal("status", f.status() == null || f.status().isBlank() ? null : f.status()));
    }
}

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
import com.rollingstone.turfclub.core.domain.LegalEntity;
import com.rollingstone.turfclub.core.form.LegalEntityForm;
import com.rollingstone.turfclub.core.repository.LegalEntityRepository;

@Service
@Transactional(readOnly = true)
public class LegalEntityService {

    private final LegalEntityRepository repository;

    public LegalEntityService(LegalEntityRepository repository) {
        this.repository = repository;
    }

    public Page<LegalEntity> search(String q, Boolean active, Pageable pageable) {
        return repository.findAll(spec(q, active), pageable);
    }

    public List<LegalEntity> export(String q, Boolean active, Sort sort) {
        return repository.findAll(spec(q, active), sort);
    }

    public List<LegalEntity> all() {
        return repository.findAllByOrderByCode();
    }

    public LegalEntity get(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Legal entity " + id));
    }

    @Transactional
    public LegalEntity save(LegalEntityForm form) {
        LegalEntity entity = form.getId() == null ? new LegalEntity() : get(form.getId());
        entity.assertVersion(form.getVersionNo());
        form.applyTo(entity);
        return repository.save(entity);
    }

    private Specification<LegalEntity> spec(String q, Boolean active) {
        return Specs.<LegalEntity>all()
                .and(Specs.containsAny(q, "code", "name", "taxIdentifier"))
                .and(Specs.equal("active", active));
    }
}

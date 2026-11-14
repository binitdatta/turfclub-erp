package com.rollingstone.turfclub.core.service;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.core.domain.Venue;
import com.rollingstone.turfclub.core.form.VenueForm;
import com.rollingstone.turfclub.core.repository.VenueRepository;

@Service
@Transactional(readOnly = true)
public class VenueService {

    private final VenueRepository repository;
    private final LegalEntityService legalEntityService;

    public VenueService(VenueRepository repository, LegalEntityService legalEntityService) {
        this.repository = repository;
        this.legalEntityService = legalEntityService;
    }

    public Page<Venue> search(String q, Long entityId, Pageable pageable) {
        return repository.findAll(spec(q, entityId), pageable);
    }

    public List<Venue> export(String q, Long entityId, Sort sort) {
        return repository.findAll(spec(q, entityId), sort);
    }

    public List<Venue> all() {
        return repository.findAllWithEntity();
    }

    public Venue get(Long id) {
        return repository.findWithEntity(id).orElseThrow(() -> new NotFoundException("Venue " + id));
    }

    public static boolean isValidZone(String zone) {
        try {
            ZoneId.of(zone);
            return true;
        } catch (DateTimeException | NullPointerException ex) {
            return false;
        }
    }

    @Transactional
    public Venue save(VenueForm form) {
        Venue venue = form.getId() == null ? new Venue() : get(form.getId());
        venue.assertVersion(form.getVersionNo());
        if (venue.isNew()) {
            venue.setCode(form.getCode());
        }
        venue.setEntity(legalEntityService.get(form.getEntityId()));
        venue.setName(form.getName());
        venue.setTimezoneName(form.getTimezoneName());
        venue.setAddress(form.getAddress());
        return repository.save(venue);
    }

    private Specification<Venue> spec(String q, Long entityId) {
        return Specs.<Venue>all()
                .and(Specs.containsAny(q, "code", "name", "address"))
                .and(Specs.equal("entity.id", entityId));
    }
}

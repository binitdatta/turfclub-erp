package com.rollingstone.turfclub.common.refdata;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.web.NotFoundException;

/**
 * Reference data maintenance + dropdown lookups.
 * The CORE service administers every module's domains; every other service only sees and edits
 * the domains whose module_code equals its own turfclub.module.code.
 * Templates use {@code ${@ref.options('UOM')}} for dropdowns.
 */
@Service("ref")
@Transactional(readOnly = true)
public class RefDataService {

    public static final String CENTRAL_MODULE = "CORE";

    private final RefDomainRepository domainRepository;
    private final RefValueRepository valueRepository;
    private final TurfClubProperties properties;

    public RefDataService(RefDomainRepository domainRepository, RefValueRepository valueRepository,
                          TurfClubProperties properties) {
        this.domainRepository = domainRepository;
        this.valueRepository = valueRepository;
        this.properties = properties;
    }

    /** True for the core service, which may administer every module's domains. */
    public boolean isCentralAdmin() {
        return CENTRAL_MODULE.equals(properties.getModule().getCode());
    }

    /** Active values of a domain for a select box (ordered by sort order, then label). */
    public List<RefValue> options(String domainCode) {
        return valueRepository.findActiveByDomainCode(domainCode);
    }

    /** Label for a stored key, or the key itself when it is not (or no longer) defined. */
    public String label(String domainCode, String key) {
        if (key == null) {
            return "";
        }
        for (RefValue value : valueRepository.findActiveByDomainCode(domainCode)) {
            if (value.getValueKey().equals(key)) {
                return value.getValueLabel();
            }
        }
        return key;
    }

    public boolean isValidKey(String domainCode, String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        return valueRepository.findActiveByDomainCode(domainCode).stream().anyMatch(v -> v.getValueKey().equals(key));
    }

    public List<RefDomain> visibleDomains(String moduleFilter) {
        if (!isCentralAdmin()) {
            return domainRepository.findByModuleCodeOrderByDomainCode(properties.getModule().getCode());
        }
        if (moduleFilter == null || moduleFilter.isBlank()) {
            return domainRepository.findAllByOrderByModuleCodeAscDomainCodeAsc();
        }
        return domainRepository.findByModuleCodeOrderByDomainCode(moduleFilter);
    }

    public RefDomain domain(Long id) {
        RefDomain domain = domainRepository.findById(id).orElseThrow(() -> new NotFoundException("Reference domain " + id));
        assertVisible(domain);
        return domain;
    }

    public List<RefValue> values(Long domainId) {
        return valueRepository.findByDomainIdOrdered(domainId);
    }

    public List<RefValue> valuesOf(List<RefDomain> domains) {
        if (domains.isEmpty()) {
            return List.of();
        }
        return valueRepository.findByDomainIds(domains.stream().map(RefDomain::getId).toList());
    }

    public long valueCount(Long domainId) {
        return valueRepository.countByDomainId(domainId);
    }

    public RefValue value(Long domainId, Long valueId) {
        RefValue value = valueRepository.findById(valueId).orElseThrow(() -> new NotFoundException("Reference value " + valueId));
        if (!value.getDomain().getId().equals(domainId)) {
            throw new NotFoundException("Reference value " + valueId);
        }
        assertVisible(value.getDomain());
        return value;
    }

    @Transactional
    public RefDomain saveDomain(RefDomainForm form) {
        RefDomain domain = form.getId() == null ? new RefDomain() : domain(form.getId());
        domain.assertVersion(form.getVersionNo());
        if (domain.isNew()) {
            domain.setDomainCode(form.getDomainCode().trim().toUpperCase(Locale.ROOT));
            domain.setModuleCode(isCentralAdmin()
                    ? form.getModuleCode().trim().toUpperCase(Locale.ROOT)
                    : properties.getModule().getCode());
        }
        domain.setName(form.getName().trim());
        domain.setDescription(blankToNull(form.getDescription()));
        return domainRepository.save(domain);
    }

    @Transactional
    public RefValue saveValue(Long domainId, RefValueForm form) {
        RefDomain domain = domain(domainId);
        if (Boolean.TRUE.equals(domain.getSystemManaged())) {
            throw new IllegalStateException("Domain " + domain.getDomainCode() + " is system managed and cannot be edited.");
        }
        RefValue value = form.getId() == null ? new RefValue() : value(domainId, form.getId());
        value.assertVersion(form.getVersionNo());
        if (value.isNew()) {
            value.setDomain(domain);
        }
        value.setValueKey(form.getValueKey().trim());
        value.setValueLabel(form.getValueLabel().trim());
        value.setSortOrder(form.getSortOrder() == null ? 0 : form.getSortOrder());
        value.setActive(form.isActive());
        return valueRepository.save(value);
    }

    @Transactional
    public void deleteValue(Long domainId, Long valueId) {
        RefValue value = value(domainId, valueId);
        if (Boolean.TRUE.equals(value.getDomain().getSystemManaged())) {
            throw new IllegalStateException("Domain is system managed.");
        }
        valueRepository.delete(value);
    }

    private void assertVisible(RefDomain domain) {
        if (!isCentralAdmin() && !properties.getModule().getCode().equals(domain.getModuleCode())) {
            throw new NotFoundException("Reference domain " + domain.getId());
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

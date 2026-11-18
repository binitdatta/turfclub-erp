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
import com.rollingstone.turfclub.core.domain.Party;
import com.rollingstone.turfclub.core.domain.PartyAddress;
import com.rollingstone.turfclub.core.domain.PartyStatus;
import com.rollingstone.turfclub.core.domain.PartyType;
import com.rollingstone.turfclub.core.form.PartyAddressForm;
import com.rollingstone.turfclub.core.form.PartyForm;
import com.rollingstone.turfclub.core.repository.PartyAddressRepository;
import com.rollingstone.turfclub.core.repository.PartyRepository;

@Service
@Transactional(readOnly = true)
public class PartyService {

    private final PartyRepository repository;
    private final PartyAddressRepository addressRepository;

    public PartyService(PartyRepository repository, PartyAddressRepository addressRepository) {
        this.repository = repository;
        this.addressRepository = addressRepository;
    }

    public Page<Party> search(String q, PartyType type, PartyStatus status, Pageable pageable) {
        return repository.findAll(spec(q, type, status), pageable);
    }

    public List<Party> export(String q, PartyType type, PartyStatus status, Sort sort) {
        return repository.findAll(spec(q, type, status), sort);
    }

    public Party get(Long id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Party " + id));
    }

    public List<PartyAddress> addresses(Long partyId) {
        return addressRepository.findByPartyId(partyId);
    }

    public PartyAddress address(Long partyId, Long addressId) {
        PartyAddress address = addressRepository.findWithParty(addressId)
                .orElseThrow(() -> new NotFoundException("Address " + addressId));
        if (!address.getParty().getId().equals(partyId)) {
            throw new NotFoundException("Address " + addressId);
        }
        return address;
    }

    @Transactional
    public Party save(PartyForm form) {
        Party party = form.getId() == null ? new Party() : get(form.getId());
        party.assertVersion(form.getVersionNo());
        form.applyTo(party);
        return repository.save(party);
    }

    /** ACTIVE / INACTIVE / BLOCKED (an account hold). Audited with the caller as updated_by. */
    @Transactional
    public Party changeStatus(Long id, PartyStatus status, Long versionNo) {
        Party party = get(id);
        if (versionNo != null) {
            party.assertVersion(versionNo);
        }
        party.setStatus(status);
        return repository.save(party);
    }

    @Transactional
    public PartyAddress saveAddress(Long partyId, PartyAddressForm form) {
        Party party = get(partyId);
        PartyAddress address = form.getId() == null ? new PartyAddress() : address(partyId, form.getId());
        address.assertVersion(form.getVersionNo());
        if (address.isNew()) {
            address.setParty(party);
        }
        form.applyTo(address);
        PartyAddress saved = addressRepository.saveAndFlush(address);
        if (Boolean.TRUE.equals(saved.getPrimaryAddress())) {
            addressRepository.clearOtherPrimary(partyId, saved.getId());
        }
        return saved;
    }

    @Transactional
    public void deleteAddress(Long partyId, Long addressId) {
        addressRepository.delete(address(partyId, addressId));
    }

    private Specification<Party> spec(String q, PartyType type, PartyStatus status) {
        return Specs.<Party>all()
                .and(Specs.containsAny(q, "displayName", "externalRef", "email", "phone"))
                .and(Specs.equal("partyType", type == null ? null : type.name()))
                .and(Specs.equal("status", status == null ? null : status.name()));
    }
}

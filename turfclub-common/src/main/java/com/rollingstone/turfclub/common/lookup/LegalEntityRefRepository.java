package com.rollingstone.turfclub.common.lookup;

import java.util.List;

import org.springframework.data.repository.Repository;

public interface LegalEntityRefRepository extends Repository<LegalEntityRef, Long> {

    List<LegalEntityRef> findByActiveTrueOrderByCode();

    LegalEntityRef findById(Long id);

    LegalEntityRef findByCode(String code);
}

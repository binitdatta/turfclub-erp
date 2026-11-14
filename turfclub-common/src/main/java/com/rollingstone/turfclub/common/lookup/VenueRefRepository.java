package com.rollingstone.turfclub.common.lookup;

import java.util.List;

import org.springframework.data.repository.Repository;

public interface VenueRefRepository extends Repository<VenueRef, Long> {

    List<VenueRef> findAllByOrderByCode();

    VenueRef findById(Long id);
}

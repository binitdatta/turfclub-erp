package com.rollingstone.turfclub.core.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rollingstone.turfclub.core.domain.AppRole;

public interface AppRoleRepository extends JpaRepository<AppRole, Long> {

    List<AppRole> findAllByOrderByCode();
}

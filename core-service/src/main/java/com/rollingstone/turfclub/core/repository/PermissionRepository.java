package com.rollingstone.turfclub.core.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rollingstone.turfclub.core.domain.Permission;

public interface PermissionRepository extends JpaRepository<Permission, Long> {

    List<Permission> findAllByOrderByCode();
}

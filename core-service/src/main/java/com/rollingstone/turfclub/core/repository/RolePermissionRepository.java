package com.rollingstone.turfclub.core.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.RolePermission;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {

    @Query("select rp from RolePermission rp join fetch rp.role join fetch rp.permission")
    List<RolePermission> findAllWithRelations();

    @Query("select rp from RolePermission rp where rp.role.id = :roleId and rp.permission.id = :permissionId")
    Optional<RolePermission> findPair(@Param("roleId") Long roleId, @Param("permissionId") Long permissionId);
}

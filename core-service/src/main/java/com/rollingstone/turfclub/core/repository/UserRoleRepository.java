package com.rollingstone.turfclub.core.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.UserRole;

public interface UserRoleRepository extends JpaRepository<UserRole, Long> {

    @Query("select ur from UserRole ur join fetch ur.role join fetch ur.entity where ur.user.id = :userId "
            + "order by ur.validFrom desc")
    List<UserRole> findByUserId(@Param("userId") Long userId);

    @Query("select ur from UserRole ur join fetch ur.user where ur.id = :id")
    Optional<UserRole> findWithUser(@Param("id") Long id);
}

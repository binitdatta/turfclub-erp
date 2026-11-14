package com.rollingstone.turfclub.core.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.Employee;

public interface EmployeeRepository extends JpaRepository<Employee, Long>, JpaSpecificationExecutor<Employee> {

    @Query("select e from Employee e join fetch e.party join fetch e.entity where e.id = :id")
    Optional<Employee> findWithRelations(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"party", "entity"})
    Page<Employee> findAll(Specification<Employee> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"party", "entity"})
    List<Employee> findAll(Specification<Employee> spec, Sort sort);

    @Query("select count(e) from Employee e where e.endDate is null or e.endDate >= current_date")
    long countCurrent();
}

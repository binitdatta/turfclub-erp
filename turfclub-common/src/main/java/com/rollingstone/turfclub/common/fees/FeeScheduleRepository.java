package com.rollingstone.turfclub.common.fees;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeeScheduleRepository extends JpaRepository<FeeSchedule, Long> {

    @Query("select f from FeeSchedule f join fetch f.entity order by f.moduleCode, f.feeCode, f.entity.code")
    List<FeeSchedule> findAllWithEntity();

    @Query("select f from FeeSchedule f join fetch f.entity where f.moduleCode = :module "
            + "order by f.feeCode, f.entity.code")
    List<FeeSchedule> findByModule(@Param("module") String module);

    @Query("select f from FeeSchedule f join fetch f.entity where f.id = :id")
    Optional<FeeSchedule> findWithEntity(@Param("id") Long id);

    @Query("select f from FeeSchedule f join fetch f.entity where f.entity.id = :entityId "
            + "and f.moduleCode = :module and f.feeCode = :feeCode and f.active = true")
    Optional<FeeSchedule> findActive(@Param("entityId") Long entityId, @Param("module") String module,
                                     @Param("feeCode") String feeCode);
}

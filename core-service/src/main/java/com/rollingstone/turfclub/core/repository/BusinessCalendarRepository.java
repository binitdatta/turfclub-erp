package com.rollingstone.turfclub.core.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.BusinessCalendarDay;

public interface BusinessCalendarRepository extends JpaRepository<BusinessCalendarDay, Long> {

    @Query("select d from BusinessCalendarDay d join fetch d.venue v "
            + "where v.id = :venueId and d.businessDate between :from and :to order by d.businessDate")
    List<BusinessCalendarDay> findRange(@Param("venueId") Long venueId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select d from BusinessCalendarDay d join fetch d.venue where d.id = :id")
    Optional<BusinessCalendarDay> findWithVenue(@Param("id") Long id);

    @Query("select d.businessDate from BusinessCalendarDay d where d.venue.id = :venueId and d.businessDate between :from and :to")
    List<LocalDate> findExistingDates(@Param("venueId") Long venueId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select count(d) from BusinessCalendarDay d where d.openForBusiness = true and d.businessDate between :from and :to")
    long countOpenBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}

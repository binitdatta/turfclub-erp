package com.rollingstone.turfclub.wagering.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.wagering.domain.TicketSelection;

public interface TicketSelectionRepository extends JpaRepository<TicketSelection, Long> {

    @Query("select s from TicketSelection s join fetch s.entry e left join fetch e.horse where s.ticket.id = :ticketId "
            + "order by s.legNo, s.selectionOrder")
    List<TicketSelection> findByTicket(@Param("ticketId") Long ticketId);

    @Query("select s from TicketSelection s join fetch s.entry e left join fetch e.horse where s.ticket.pool.id = :poolId "
            + "order by s.ticket.id, s.legNo, s.selectionOrder")
    List<TicketSelection> findByPool(@Param("poolId") Long poolId);

    @Query("select s from TicketSelection s join fetch s.entry e left join fetch e.horse where s.ticket.id in :ticketIds "
            + "order by s.ticket.id, s.legNo, s.selectionOrder")
    List<TicketSelection> findByTickets(@Param("ticketIds") List<Long> ticketIds);
}

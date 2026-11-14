package com.rollingstone.turfclub.gl.service;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.gl.domain.OutboxEventView;
import com.rollingstone.turfclub.gl.repository.OutboxEventViewRepository;

/** Finance's view of every module's accounting-event outbox, with "retry" for FAILED events. */
@Service
@Transactional(readOnly = true)
public class OutboxMonitorService {

    private final OutboxEventViewRepository repository;
    private final JdbcTemplate jdbc;

    public OutboxMonitorService(OutboxEventViewRepository repository, JdbcTemplate jdbc) {
        this.repository = repository;
        this.jdbc = jdbc;
    }

    public Page<OutboxEventView> search(String q, String module, String status, Pageable pageable) {
        return repository.findAll(spec(q, module, status), pageable);
    }

    public List<OutboxEventView> export(String q, String module, String status, Sort sort) {
        return repository.findAll(spec(q, module, status), sort);
    }

    /** FAILED -> PENDING with the attempt counter reset; the owning module's relay picks it up again. */
    @Transactional
    public boolean retry(Long id) {
        return jdbc.update("UPDATE integration.accounting_event_outbox SET status = 'PENDING', attempts = 0, "
                + "next_attempt_at = UTC_TIMESTAMP(6), updated_by = ? WHERE id = ? AND status = 'FAILED'",
                ActorContext.currentActor(), id) == 1;
    }

    private Specification<OutboxEventView> spec(String q, String module, String status) {
        return Specs.<OutboxEventView>all()
                .and(Specs.containsAny(q, "sourceReference", "eventCode", "description", "lastError"))
                .and(Specs.equal("sourceModule", module))
                .and(Specs.equal("status", status));
    }
}

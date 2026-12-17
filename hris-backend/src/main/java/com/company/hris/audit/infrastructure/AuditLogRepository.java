package com.company.hris.audit.infrastructure;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.audit.domain.AuditLogEntry;

public interface AuditLogRepository extends JpaRepository<AuditLogEntry, UUID> {

    @Query("""
            select a from AuditLogEntry a
            where (:action is null or a.action = :action)
              and (:actor is null or a.actorUsername = :actor)
            """)
    Page<AuditLogEntry> search(@Param("action") String action, @Param("actor") String actor, Pageable pageable);
}

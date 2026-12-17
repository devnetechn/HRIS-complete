package com.company.hris.audit.application;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.company.hris.audit.domain.AuditLogEntry;
import com.company.hris.audit.infrastructure.AuditLogRepository;
import com.company.hris.common.web.CorrelationIdFilter;
import com.company.hris.security.application.AuthenticatedUser;
import com.company.hris.security.application.CurrentUser;

import tools.jackson.databind.json.JsonMapper;

@Service
public class AuditService {

    private static final int MAX_PAGE_SIZE = 200;

    private final AuditLogRepository repository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, JsonMapper jsonMapper, Clock clock) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /**
     * Writes within the caller's transaction, so the entry is committed only if the audited
     * change is committed.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditEvent event) {
        repository.save(toEntry(event));
    }

    /**
     * Writes in its own transaction. Use for denials and failures whose surrounding
     * transaction rolls back (or does not exist) but which must still be on record.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependently(AuditEvent event) {
        repository.save(toEntry(event));
    }

    @Transactional(readOnly = true)
    public Page<AuditLogEntry> search(String action, String actorUsername, int page, int size) {
        int boundedSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        PageRequest request = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "occurredAt"));
        return repository.search(blankToNull(action), blankToNull(actorUsername), request);
    }

    /**
     * Fills the actor and client address from the current request when the event does not set them,
     * so services only describe what happened.
     */
    private AuditLogEntry toEntry(AuditEvent event) {
        Map<String, ?> details = event.details();
        String json = details == null || details.isEmpty() ? null : jsonMapper.writeValueAsString(details);
        UUID actorId = event.actorUserId();
        String actorName = event.actorUsername();
        if (actorId == null && actorName == null) {
            Optional<AuthenticatedUser> current = CurrentUser.get();
            actorId = current.map(AuthenticatedUser::userId).orElse(null);
            actorName = current.map(AuthenticatedUser::username).orElse(null);
        }
        String ip = event.ipAddress() != null ? event.ipAddress() : currentRequestAddress();
        return new AuditLogEntry(clock.instant(), actorId, actorName, event.action(),
                event.entityType(), event.entityId(), event.outcome(), json, ip, CorrelationIdFilter.current());
    }

    private static String currentRequestAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getRemoteAddr();
        }
        return null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

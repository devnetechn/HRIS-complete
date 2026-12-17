package com.company.hris.attendance.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** Marks a punch as not counted. Insert-only, like the punch itself. */
@Entity
@Immutable
@Table(name = "attendance_punch_voids")
public class PunchVoid implements Persistable<UUID> {

    @Id
    @Column(name = "punch_id")
    private UUID punchId;

    @Column(nullable = false)
    private String reason;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @Column(name = "voided_at", nullable = false)
    private Instant voidedAt;

    @Transient
    private boolean fresh;

    protected PunchVoid() {
    }

    public PunchVoid(UUID punchId, String reason, UUID voidedBy, Instant voidedAt) {
        this.punchId = punchId;
        this.reason = reason;
        this.voidedBy = voidedBy;
        this.voidedAt = voidedAt;
        this.fresh = true;
    }

    @Override
    public UUID getId() {
        return punchId;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    public String getReason() {
        return reason;
    }

    public UUID getVoidedBy() {
        return voidedBy;
    }

    public Instant getVoidedAt() {
        return voidedAt;
    }
}

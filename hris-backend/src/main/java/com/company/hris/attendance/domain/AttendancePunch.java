package com.company.hris.attendance.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

import com.company.hris.contracts.attendance.PunchSource;
import com.company.hris.contracts.attendance.PunchType;

/** A raw punch. Insert-only: the database rejects updates and deletes. */
@Entity
@Immutable
@Table(name = "attendance_punches")
public class AttendancePunch {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "punch_time", nullable = false)
    private Instant punchTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "punch_type", nullable = false)
    private PunchType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PunchSource source;

    @Column(name = "original_value")
    private String originalValue;

    @Column(name = "import_batch_id")
    private UUID importBatchId;

    private String reason;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected AttendancePunch() {
    }

    public static AttendancePunch manual(UUID employeeId, Instant punchTime, PunchType type, String originalValue,
                                         String reason, UUID recordedBy, Instant recordedAt) {
        AttendancePunch punch = new AttendancePunch();
        punch.employeeId = employeeId;
        punch.punchTime = punchTime;
        punch.type = type;
        punch.source = PunchSource.MANUAL;
        punch.originalValue = originalValue;
        punch.reason = reason;
        punch.recordedBy = recordedBy;
        punch.recordedAt = recordedAt;
        return punch;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public Instant getPunchTime() {
        return punchTime;
    }

    public PunchType getType() {
        return type;
    }

    public PunchSource getSource() {
        return source;
    }

    public String getReason() {
        return reason;
    }

    public UUID getRecordedBy() {
        return recordedBy;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}

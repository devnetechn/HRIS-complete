package com.company.hris.employee.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.EmploymentType;

/** Snapshot of employment after a change. Append-only (enforced by a database trigger). */
@Entity
@Immutable
@Table(name = "employment_history")
public class EmploymentHistoryEntry {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, updatable = false)
    private Employee employee;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, updatable = false)
    private EmploymentChangeType changeType;

    @Column(name = "effective_date", nullable = false, updatable = false)
    private LocalDate effectiveDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false, updatable = false)
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "position_id", nullable = false, updatable = false)
    private Position position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supervisor_id", updatable = false)
    private Employee supervisor;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false, updatable = false)
    private EmploymentType employmentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_status", nullable = false, updatable = false)
    private EmploymentStatus employmentStatus;

    @Column(updatable = false)
    private String remarks;

    @Column(name = "recorded_by", updatable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected EmploymentHistoryEntry() {
    }

    public static EmploymentHistoryEntry snapshot(EmploymentDetails details, EmploymentChangeType changeType,
                                                  LocalDate effectiveDate, String remarks, UUID recordedBy,
                                                  Instant recordedAt) {
        EmploymentHistoryEntry entry = new EmploymentHistoryEntry();
        entry.employee = details.getEmployee();
        entry.changeType = changeType;
        entry.effectiveDate = effectiveDate;
        entry.department = details.getDepartment();
        entry.position = details.getPosition();
        entry.supervisor = details.getSupervisor();
        entry.employmentType = details.getEmploymentType();
        entry.employmentStatus = details.getEmploymentStatus();
        entry.remarks = remarks;
        entry.recordedBy = recordedBy;
        entry.recordedAt = recordedAt;
        return entry;
    }

    public UUID getId() {
        return id;
    }

    public EmploymentChangeType getChangeType() {
        return changeType;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public Department getDepartment() {
        return department;
    }

    public Position getPosition() {
        return position;
    }

    public Employee getSupervisor() {
        return supervisor;
    }

    public EmploymentType getEmploymentType() {
        return employmentType;
    }

    public EmploymentStatus getEmploymentStatus() {
        return employmentStatus;
    }

    public String getRemarks() {
        return remarks;
    }

    public UUID getRecordedBy() {
        return recordedBy;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }
}

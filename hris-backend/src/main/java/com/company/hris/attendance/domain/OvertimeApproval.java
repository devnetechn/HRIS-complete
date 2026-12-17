package com.company.hris.attendance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

/** Overtime approved for payroll on one date. Payroll pays the smaller of this and the time record's overtime. */
@Entity
@Table(name = "overtime_approvals")
public class OvertimeApproval {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "work_date", nullable = false, updatable = false)
    private LocalDate workDate;

    @Column(name = "approved_minutes", nullable = false)
    private int approvedMinutes;

    @Column(nullable = false)
    private String reason;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at", nullable = false)
    private Instant approvedAt;

    @Version
    private Long version;

    protected OvertimeApproval() {
    }

    public OvertimeApproval(UUID employeeId, LocalDate workDate) {
        this.employeeId = employeeId;
        this.workDate = workDate;
    }

    public void approve(int minutes, String reason, UUID by, Instant at) {
        this.approvedMinutes = minutes;
        this.reason = reason;
        this.approvedBy = by;
        this.approvedAt = at;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public int getApprovedMinutes() {
        return approvedMinutes;
    }

    public String getReason() {
        return reason;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }
}

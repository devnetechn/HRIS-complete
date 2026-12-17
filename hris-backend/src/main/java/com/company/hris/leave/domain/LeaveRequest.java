package com.company.hris.leave.domain;

import java.math.BigDecimal;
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
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

import com.company.hris.contracts.leave.LeaveStatus;

/**
 * A filed leave. What was filed never changes; only the status moves forward. The database enforces
 * the allowed transitions and rejects deletes.
 */
@Entity
@Table(name = "leave_requests")
public class LeaveRequest {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "leave_type_id", nullable = false, updatable = false)
    private LeaveType leaveType;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false, updatable = false)
    private LocalDate endDate;

    @Column(name = "half_day", nullable = false, updatable = false)
    private boolean halfDay;

    @Column(nullable = false, updatable = false)
    private BigDecimal days;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LeaveStatus status;

    @Column(name = "filed_by", updatable = false)
    private UUID filedBy;

    @Column(name = "filed_at", nullable = false, updatable = false)
    private Instant filedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note")
    private String decisionNote;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Version
    private Long version;

    protected LeaveRequest() {
    }

    public LeaveRequest(UUID employeeId, LeaveType leaveType, LocalDate startDate, LocalDate endDate, boolean halfDay,
                        BigDecimal days, String reason, UUID filedBy, Instant filedAt) {
        this.employeeId = employeeId;
        this.leaveType = leaveType;
        this.startDate = startDate;
        this.endDate = endDate;
        this.halfDay = halfDay;
        this.days = days;
        this.reason = reason;
        this.status = LeaveStatus.PENDING;
        this.filedBy = filedBy;
        this.filedAt = filedAt;
    }

    public void approve(UUID by, Instant at, String note) {
        requireStatus(LeaveStatus.PENDING);
        this.status = LeaveStatus.APPROVED;
        this.decidedBy = by;
        this.decidedAt = at;
        this.decisionNote = note;
    }

    public void reject(UUID by, Instant at, String note) {
        requireStatus(LeaveStatus.PENDING);
        this.status = LeaveStatus.REJECTED;
        this.decidedBy = by;
        this.decidedAt = at;
        this.decisionNote = note;
    }

    public void cancel(UUID by, Instant at, String reason) {
        if (status != LeaveStatus.PENDING && status != LeaveStatus.APPROVED) {
            throw new IllegalStateException("only pending or approved leave can be cancelled");
        }
        this.status = LeaveStatus.CANCELLED;
        this.cancelledBy = by;
        this.cancelledAt = at;
        this.cancelReason = reason;
    }

    private void requireStatus(LeaveStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("leave is " + status + ", expected " + expected);
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public LeaveType getLeaveType() {
        return leaveType;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public boolean isHalfDay() {
        return halfDay;
    }

    public BigDecimal getDays() {
        return days;
    }

    public String getReason() {
        return reason;
    }

    public LeaveStatus getStatus() {
        return status;
    }

    public UUID getFiledBy() {
        return filedBy;
    }

    public Instant getFiledAt() {
        return filedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public UUID getCancelledBy() {
        return cancelledBy;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public Long getVersion() {
        return version;
    }
}

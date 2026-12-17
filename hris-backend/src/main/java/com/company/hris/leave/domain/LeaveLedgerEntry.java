package com.company.hris.leave.domain;

import java.math.BigDecimal;
import java.time.Instant;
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

import com.company.hris.contracts.leave.LeaveEntryType;

/** One movement of leave credits. Insert-only; the database rejects updates and deletes. */
@Entity
@Immutable
@Table(name = "leave_ledger_entries")
public class LeaveLedgerEntry {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "leave_type_id", nullable = false)
    private LeaveType leaveType;

    @Column(name = "leave_year", nullable = false)
    private short year;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false)
    private LeaveEntryType entryType;

    @Column(nullable = false)
    private BigDecimal days;

    @Column(name = "leave_request_id")
    private UUID leaveRequestId;

    @Column(nullable = false)
    private String reason;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    protected LeaveLedgerEntry() {
    }

    public LeaveLedgerEntry(UUID employeeId, LeaveType leaveType, int year, LeaveEntryType entryType, BigDecimal days,
                            UUID leaveRequestId, String reason, UUID recordedBy, Instant recordedAt) {
        this.employeeId = employeeId;
        this.leaveType = leaveType;
        this.year = (short) year;
        this.entryType = entryType;
        this.days = days;
        this.leaveRequestId = leaveRequestId;
        this.reason = reason;
        this.recordedBy = recordedBy;
        this.recordedAt = recordedAt;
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

    public int getYear() {
        return year;
    }

    public LeaveEntryType getEntryType() {
        return entryType;
    }

    public BigDecimal getDays() {
        return days;
    }

    public UUID getLeaveRequestId() {
        return leaveRequestId;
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

package com.company.hris.attendance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.UuidGenerator;

/**
 * An effective-dated schedule assignment. Immutable except that an open assignment is closed once,
 * when a newer one takes effect; the database rejects any other update and all deletes.
 */
@Entity
@Table(name = "employee_schedules")
public class EmployeeSchedule {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shift_id", nullable = false, updatable = false)
    private Shift shift;

    @Column(name = "rest_day_mask", nullable = false, updatable = false)
    private short restDayMask;

    @Column(name = "effective_from", nullable = false, updatable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(name = "recorded_by", updatable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected EmployeeSchedule() {
    }

    public EmployeeSchedule(UUID employeeId, Shift shift, int restDayMask, LocalDate effectiveFrom, String reason,
                            UUID recordedBy, Instant recordedAt) {
        this.employeeId = employeeId;
        this.shift = shift;
        this.restDayMask = (short) restDayMask;
        this.effectiveFrom = effectiveFrom;
        this.reason = reason;
        this.recordedBy = recordedBy;
        this.recordedAt = recordedAt;
    }

    public boolean isOpen() {
        return effectiveTo == null;
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(effectiveFrom) && (effectiveTo == null || !date.isAfter(effectiveTo));
    }

    public void closeOn(LocalDate lastDay) {
        if (effectiveTo != null) {
            throw new IllegalStateException("assignment is already closed");
        }
        if (lastDay.isBefore(effectiveFrom)) {
            throw new IllegalArgumentException("closing date precedes the start of the assignment");
        }
        this.effectiveTo = lastDay;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public Shift getShift() {
        return shift;
    }

    public int getRestDayMask() {
        return restDayMask;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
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

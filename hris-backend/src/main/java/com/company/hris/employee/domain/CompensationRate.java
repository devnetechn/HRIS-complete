package com.company.hris.employee.domain;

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

import org.hibernate.annotations.UuidGenerator;

import com.company.hris.contracts.employee.RateType;

/**
 * An effective-dated pay rate. Immutable except that an open rate is closed once, when a newer
 * rate takes effect; the database rejects any other update and all deletes.
 */
@Entity
@Table(name = "compensation_rates")
public class CompensationRate {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, updatable = false)
    private Employee employee;

    @Enumerated(EnumType.STRING)
    @Column(name = "rate_type", nullable = false, updatable = false)
    private RateType rateType;

    @Column(nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal amount;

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

    protected CompensationRate() {
    }

    public CompensationRate(Employee employee, RateType rateType, BigDecimal amount, LocalDate effectiveFrom,
                            String reason, UUID recordedBy, Instant recordedAt) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        this.employee = employee;
        this.rateType = rateType;
        this.amount = amount.setScale(2, java.math.RoundingMode.UNNECESSARY);
        this.effectiveFrom = effectiveFrom;
        this.reason = reason;
        this.recordedBy = recordedBy;
        this.recordedAt = recordedAt;
    }

    public boolean isOpen() {
        return effectiveTo == null;
    }

    public void closeOn(LocalDate lastDay) {
        if (effectiveTo != null) {
            throw new IllegalStateException("rate is already closed");
        }
        if (lastDay.isBefore(effectiveFrom)) {
            throw new IllegalArgumentException("closing date precedes the start of the rate");
        }
        this.effectiveTo = lastDay;
    }

    public UUID getId() {
        return id;
    }

    public RateType getRateType() {
        return rateType;
    }

    public BigDecimal getAmount() {
        return amount;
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

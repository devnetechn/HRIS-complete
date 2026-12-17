package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.UuidGenerator;

import com.company.hris.contracts.payroll.PayrollStatus;

/**
 * A payroll run of one period. DRAFT runs are computed and recomputed; SUBMITTED and APPROVED runs can
 * be returned to DRAFT; FINALIZED and CANCELLED runs never change (the database enforces it).
 */
@Entity
@Table(name = "payroll_runs")
public class PayrollRun {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "period_id", nullable = false, updatable = false)
    private UUID periodId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PayrollStatus status = PayrollStatus.DRAFT;

    @Column(name = "settings_snapshot")
    private String settingsSnapshot;

    @Column(name = "computed_by")
    private UUID computedBy;
    @Column(name = "computed_at")
    private Instant computedAt;
    @Column(name = "submitted_by")
    private UUID submittedBy;
    @Column(name = "submitted_at")
    private Instant submittedAt;
    @Column(name = "approved_by")
    private UUID approvedBy;
    @Column(name = "approved_at")
    private Instant approvedAt;
    @Column(name = "finalized_by")
    private UUID finalizedBy;
    @Column(name = "finalized_at")
    private Instant finalizedAt;
    @Column(name = "cancelled_by")
    private UUID cancelledBy;
    @Column(name = "cancelled_at")
    private Instant cancelledAt;
    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "employee_count", nullable = false)
    private int employeeCount;
    @Column(name = "total_gross", nullable = false)
    private BigDecimal totalGross = BigDecimal.ZERO;
    @Column(name = "total_deductions", nullable = false)
    private BigDecimal totalDeductions = BigDecimal.ZERO;
    @Column(name = "total_net", nullable = false)
    private BigDecimal totalNet = BigDecimal.ZERO;
    @Column(name = "total_employer", nullable = false)
    private BigDecimal totalEmployer = BigDecimal.ZERO;
    @Column(name = "run_warnings")
    private String runWarnings;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private Long version;

    protected PayrollRun() {
    }

    public PayrollRun(UUID periodId, UUID createdBy, Instant createdAt) {
        this.periodId = periodId;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void computed(String settingsSnapshot, String runWarnings, UUID by, Instant at) {
        this.settingsSnapshot = settingsSnapshot;
        this.runWarnings = runWarnings;
        this.computedBy = by;
        this.computedAt = at;
    }

    public void totals(int employeeCount, BigDecimal gross, BigDecimal deductions, BigDecimal net,
                       BigDecimal employer) {
        this.employeeCount = employeeCount;
        this.totalGross = gross;
        this.totalDeductions = deductions;
        this.totalNet = net;
        this.totalEmployer = employer;
    }

    public void submit(UUID by, Instant at) {
        status = PayrollStatus.SUBMITTED;
        submittedBy = by;
        submittedAt = at;
        approvedBy = null;
        approvedAt = null;
    }

    public void approve(UUID by, Instant at) {
        status = PayrollStatus.APPROVED;
        approvedBy = by;
        approvedAt = at;
    }

    public void returnToDraft() {
        status = PayrollStatus.DRAFT;
        submittedBy = null;
        submittedAt = null;
        approvedBy = null;
        approvedAt = null;
    }

    public void finalizeRun(UUID by, Instant at) {
        status = PayrollStatus.FINALIZED;
        finalizedBy = by;
        finalizedAt = at;
    }

    public void cancel(String reason, UUID by, Instant at) {
        status = PayrollStatus.CANCELLED;
        cancelReason = reason;
        cancelledBy = by;
        cancelledAt = at;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPeriodId() {
        return periodId;
    }

    public PayrollStatus getStatus() {
        return status;
    }

    public String getSettingsSnapshot() {
        return settingsSnapshot;
    }

    public UUID getComputedBy() {
        return computedBy;
    }

    public Instant getComputedAt() {
        return computedAt;
    }

    public UUID getSubmittedBy() {
        return submittedBy;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public UUID getFinalizedBy() {
        return finalizedBy;
    }

    public Instant getFinalizedAt() {
        return finalizedAt;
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

    public int getEmployeeCount() {
        return employeeCount;
    }

    public BigDecimal getTotalGross() {
        return totalGross;
    }

    public BigDecimal getTotalDeductions() {
        return totalDeductions;
    }

    public BigDecimal getTotalNet() {
        return totalNet;
    }

    public BigDecimal getTotalEmployer() {
        return totalEmployer;
    }

    public String getRunWarnings() {
        return runWarnings;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}

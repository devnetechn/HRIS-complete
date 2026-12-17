package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

import com.company.hris.contracts.payroll.LoanStatus;
import com.company.hris.contracts.payroll.LoanType;

/** A loan paid back through payroll. Its balance comes from the finalized payroll lines, not from here. */
@Entity
@Table(name = "employee_loans")
public class EmployeeLoan {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "loan_type", nullable = false, updatable = false)
    private LoanType loanType;

    @Column(nullable = false, updatable = false)
    private String description;

    @Column(nullable = false, updatable = false)
    private BigDecimal principal;

    @Column(nullable = false, updatable = false)
    private BigDecimal amortization;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LoanStatus status = LoanStatus.ACTIVE;

    @Column(name = "stop_reason")
    private String stopReason;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private Long version;

    protected EmployeeLoan() {
    }

    public EmployeeLoan(UUID employeeId, LoanType loanType, String description, BigDecimal principal,
                        BigDecimal amortization, LocalDate startDate, UUID createdBy, Instant createdAt) {
        this.employeeId = employeeId;
        this.loanType = loanType;
        this.description = description;
        this.principal = principal;
        this.amortization = amortization;
        this.startDate = startDate;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void stop(String reason) {
        this.status = LoanStatus.STOPPED;
        this.stopReason = reason;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public LoanType getLoanType() {
        return loanType;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getPrincipal() {
        return principal;
    }

    public BigDecimal getAmortization() {
        return amortization;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LoanStatus getStatus() {
        return status;
    }

    public String getStopReason() {
        return stopReason;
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

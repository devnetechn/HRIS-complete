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

import com.company.hris.contracts.payroll.PayItemKind;

/** A recurring allowance or deduction. Payroll results keep their own copy, so changing it changes no past pay. */
@Entity
@Table(name = "employee_pay_items")
public class EmployeePayItem {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PayItemKind kind;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private boolean taxable;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private Long version;

    protected EmployeePayItem() {
    }

    public EmployeePayItem(UUID employeeId, UUID createdBy, Instant createdAt) {
        this.employeeId = employeeId;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public void update(PayItemKind kind, String name, BigDecimal amount, boolean taxable, LocalDate effectiveFrom,
                       LocalDate effectiveTo) {
        this.kind = kind;
        this.name = name;
        this.amount = amount;
        this.taxable = taxable;
        this.effectiveFrom = effectiveFrom;
        this.effectiveTo = effectiveTo;
    }

    public boolean overlaps(LocalDate from, LocalDate to) {
        return !effectiveFrom.isAfter(to) && (effectiveTo == null || !effectiveTo.isBefore(from));
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmployeeId() {
        return employeeId;
    }

    public PayItemKind getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public boolean isTaxable() {
        return taxable;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}

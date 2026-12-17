package com.company.hris.employee.domain;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.EmploymentType;

/**
 * The employee's current employment. Every change to it is made through
 * {@code EmploymentService}, which also appends an {@link EmploymentHistoryEntry}.
 */
@Entity
@Table(name = "employment_details")
public class EmploymentDetails {

    @Id
    @Column(name = "employee_id")
    private UUID employeeId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "position_id", nullable = false)
    private Position position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supervisor_id")
    private Employee supervisor;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false)
    private EmploymentType employmentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_status", nullable = false)
    private EmploymentStatus employmentStatus;

    @Column(name = "hire_date", nullable = false)
    private LocalDate hireDate;

    @Column(name = "regularization_date")
    private LocalDate regularizationDate;

    @Column(name = "separation_date")
    private LocalDate separationDate;

    @Column(name = "separation_reason")
    private String separationReason;

    protected EmploymentDetails() {
    }

    public EmploymentDetails(Employee employee, Department department, Position position, Employee supervisor,
                             EmploymentType employmentType, LocalDate hireDate) {
        this.employee = employee;
        this.department = department;
        this.position = position;
        this.supervisor = supervisor;
        this.employmentType = employmentType;
        this.employmentStatus = EmploymentStatus.ACTIVE;
        this.hireDate = hireDate;
        if (employmentType == EmploymentType.REGULAR) {
            this.regularizationDate = hireDate;
        }
    }

    void assign(Department department, Position position) {
        this.department = department;
        this.position = position;
    }

    void setSupervisor(Employee supervisor) {
        this.supervisor = supervisor;
    }

    void setEmploymentType(EmploymentType type, LocalDate effectiveDate) {
        this.employmentType = type;
        if (type == EmploymentType.REGULAR && regularizationDate == null) {
            this.regularizationDate = effectiveDate;
        }
    }

    void setStatus(EmploymentStatus status) {
        this.employmentStatus = status;
    }

    void separate(EmploymentStatus status, LocalDate date, String reason) {
        this.employmentStatus = status;
        this.separationDate = date;
        this.separationReason = reason;
    }

    void rehire(LocalDate date, EmploymentType type) {
        this.employmentStatus = EmploymentStatus.ACTIVE;
        this.hireDate = date;
        this.employmentType = type;
        this.regularizationDate = type == EmploymentType.REGULAR ? date : null;
        this.separationDate = null;
        this.separationReason = null;
    }

    public Employee getEmployee() {
        return employee;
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

    public LocalDate getHireDate() {
        return hireDate;
    }

    public LocalDate getRegularizationDate() {
        return regularizationDate;
    }

    public LocalDate getSeparationDate() {
        return separationDate;
    }

    public String getSeparationReason() {
        return separationReason;
    }
}

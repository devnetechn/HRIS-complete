package com.company.hris.employee.domain;

import java.time.LocalDate;
import java.util.Objects;

import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.EmploymentType;

/** Validates an employment change against the current employment and applies it. */
public final class EmploymentChangePolicy {

    private static final int MAX_SUPERVISOR_DEPTH = 50;

    private EmploymentChangePolicy() {
    }

    /**
     * @param position          new position, or null to keep (its department becomes the employee's)
     * @param supervisorChanged true when {@code supervisor} should be applied, even if null (clears it)
     */
    public record Change(
            EmploymentChangeType type,
            LocalDate effectiveDate,
            Position position,
            EmploymentType employmentType,
            EmploymentStatus status,
            Employee supervisor,
            boolean supervisorChanged,
            String remarks) {
    }

    public static void apply(EmploymentDetails current, Change change, LocalDate today, LocalDate latestEffectiveDate) {
        validateDates(current, change, today, latestEffectiveDate);
        EmploymentStatus status = current.getEmploymentStatus();
        if (status.isSeparated() && change.type() != EmploymentChangeType.REHIRE) {
            throw rule("EMPLOYEE_SEPARATED", "This employee is separated. Record a rehire first.");
        }

        switch (change.type()) {
            case HIRED -> throw rule("INVALID_CHANGE", "Hiring is recorded when the employee is created.");
            case TRANSFER -> {
                Position position = require(change.position(), "Select the new position.");
                if (position.getId().equals(current.getPosition().getId())) {
                    throw rule("NO_CHANGE", "The employee already holds this position.");
                }
                assign(current, position);
            }
            case PROMOTION -> {
                Position position = require(change.position(), "Select the new position.");
                if (position.getId().equals(current.getPosition().getId())) {
                    throw rule("NO_CHANGE", "The employee already holds this position.");
                }
                assign(current, position);
            }
            case REGULARIZATION -> {
                if (current.getEmploymentType() == EmploymentType.REGULAR) {
                    throw rule("NO_CHANGE", "The employee is already regular.");
                }
                requireActive(status);
                current.setEmploymentType(EmploymentType.REGULAR, change.effectiveDate());
            }
            case EMPLOYMENT_TYPE_CHANGE -> {
                EmploymentType type = require(change.employmentType(), "Select the new employment type.");
                if (type == current.getEmploymentType()) {
                    throw rule("NO_CHANGE", "The employee already has this employment type.");
                }
                current.setEmploymentType(type, change.effectiveDate());
            }
            case SUSPENSION -> {
                requireActive(status);
                requireRemarks(change, "Enter the reason for the suspension.");
                current.setStatus(EmploymentStatus.SUSPENDED);
            }
            case REINSTATEMENT -> {
                if (status != EmploymentStatus.SUSPENDED && status != EmploymentStatus.INACTIVE) {
                    throw rule("INVALID_CHANGE", "Only suspended or inactive employees can be reinstated.");
                }
                current.setStatus(EmploymentStatus.ACTIVE);
            }
            case SEPARATION -> {
                EmploymentStatus target = require(change.status(), "Select the separation type.");
                if (!target.isSeparated()) {
                    throw rule("INVALID_CHANGE", target + " is not a separation status.");
                }
                requireRemarks(change, "Enter the reason for the separation.");
                current.separate(target, change.effectiveDate(), change.remarks().trim());
            }
            case REHIRE -> {
                if (!status.isSeparated()) {
                    throw rule("INVALID_CHANGE", "Only separated employees can be rehired.");
                }
                if (!change.effectiveDate().isAfter(current.getSeparationDate())) {
                    throw rule("INVALID_DATE", "The rehire date must be after the separation date ("
                            + current.getSeparationDate() + ").");
                }
                EmploymentType type = require(change.employmentType(), "Select the employment type for the rehire.");
                if (change.position() != null) {
                    assign(current, change.position());
                }
                current.rehire(change.effectiveDate(), type);
            }
            case SUPERVISOR_CHANGE -> {
                if (!change.supervisorChanged()) {
                    throw rule("INVALID_CHANGE", "Select the new supervisor.");
                }
                if (sameEmployee(change.supervisor(), current.getSupervisor())) {
                    throw rule("NO_CHANGE", "This is already the employee's supervisor.");
                }
            }
        }

        if (change.supervisorChanged()) {
            validateSupervisor(current.getEmployee(), change.supervisor());
            current.setSupervisor(change.supervisor());
        }
    }

    /** Rejects self-supervision, separated supervisors and reporting loops. */
    public static void validateSupervisor(Employee employee, Employee supervisor) {
        if (supervisor == null) {
            return;
        }
        if (employee != null && sameEmployee(employee, supervisor)) {
            throw rule("INVALID_SUPERVISOR", "An employee cannot be their own supervisor.");
        }
        if (supervisor.getEmployment().getEmploymentStatus().isSeparated()) {
            throw rule("INVALID_SUPERVISOR", "The selected supervisor is no longer employed.");
        }
        Employee cursor = supervisor;
        for (int depth = 0; cursor != null && depth < MAX_SUPERVISOR_DEPTH; depth++) {
            if (employee != null && sameEmployee(cursor, employee)) {
                throw rule("INVALID_SUPERVISOR", "This assignment would create a reporting loop.");
            }
            cursor = cursor.getEmployment().getSupervisor();
        }
    }

    private static void validateDates(EmploymentDetails current, Change change, LocalDate today,
                                      LocalDate latestEffectiveDate) {
        LocalDate date = change.effectiveDate();
        if (date.isAfter(today)) {
            throw rule("INVALID_DATE", "The effective date cannot be in the future.");
        }
        if (change.type() != EmploymentChangeType.REHIRE && date.isBefore(current.getHireDate())) {
            throw rule("INVALID_DATE", "The effective date cannot be before the hire date (" + current.getHireDate() + ").");
        }
        if (latestEffectiveDate != null && date.isBefore(latestEffectiveDate)) {
            throw rule("INVALID_DATE", "The effective date cannot be earlier than the latest recorded change ("
                    + latestEffectiveDate + ").");
        }
    }

    private static void assign(EmploymentDetails current, Position position) {
        if (!position.isActive() || !position.getDepartment().isActive()) {
            throw rule("INACTIVE_POSITION", "The selected position or its department is inactive.");
        }
        current.assign(position.getDepartment(), position);
    }

    private static void requireActive(EmploymentStatus status) {
        if (status != EmploymentStatus.ACTIVE) {
            throw rule("INVALID_CHANGE", "This change requires an active employee (current status: " + status + ").");
        }
    }

    private static void requireRemarks(Change change, String message) {
        if (change.remarks() == null || change.remarks().isBlank()) {
            throw rule("REMARKS_REQUIRED", message);
        }
    }

    private static <T> T require(T value, String message) {
        if (value == null) {
            throw rule("MISSING_FIELD", message);
        }
        return value;
    }

    private static boolean sameEmployee(Employee a, Employee b) {
        if (a == null || b == null) {
            return a == b;
        }
        return Objects.equals(a.getId(), b.getId());
    }

    private static BusinessRuleException rule(String code, String message) {
        return new BusinessRuleException(code, message);
    }
}

package com.company.hris.employee.application;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.company.hris.common.crypto.FieldEncryptor;
import com.company.hris.common.error.ConflictException;
import com.company.hris.contracts.employee.GovernmentIdsRequest;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.domain.GovernmentIdType;
import com.company.hris.employee.infrastructure.EmployeeRepository;

/** Validates, de-duplicates and encrypts government identifiers. */
@Component
public class GovernmentIdService {

    private final FieldEncryptor encryptor;
    private final EmployeeRepository employees;

    public GovernmentIdService(FieldEncryptor encryptor, EmployeeRepository employees) {
        this.encryptor = encryptor;
        this.employees = employees;
    }

    /**
     * Applies the request (null = keep, blank = clear) and returns the names of the IDs that changed.
     * Never returns or logs the numbers themselves.
     */
    public List<String> apply(Employee employee, GovernmentIdsRequest request) {
        List<String> changed = new ArrayList<>();
        if (request == null) {
            return changed;
        }
        applyOne(employee, GovernmentIdType.TIN, request.tin(), changed);
        applyOne(employee, GovernmentIdType.SSS, request.sss(), changed);
        applyOne(employee, GovernmentIdType.PHILHEALTH, request.philhealth(), changed);
        applyOne(employee, GovernmentIdType.PAGIBIG, request.pagibig(), changed);
        return changed;
    }

    private void applyOne(Employee employee, GovernmentIdType type, String input, List<String> changed) {
        if (input == null) {
            return;
        }
        String digits = type.normalize(input);
        String index = encryptor.blindIndex(digits == null ? null : type.name() + ":" + digits);
        if (java.util.Objects.equals(index, employee.governmentIdIndex(type))) {
            return;
        }
        if (index != null && isTaken(type, index)) {
            throw new ConflictException("DUPLICATE_GOVERNMENT_ID",
                    "This " + type.label() + " is already recorded for another employee.");
        }
        employee.setGovernmentId(type, encryptor.encrypt(digits), index);
        changed.add(type.name());
    }

    private boolean isTaken(GovernmentIdType type, String index) {
        return switch (type) {
            case TIN -> employees.existsByTinIndex(index);
            case SSS -> employees.existsBySssIndex(index);
            case PHILHEALTH -> employees.existsByPhilhealthIndex(index);
            case PAGIBIG -> employees.existsByPagibigIndex(index);
        };
    }
}

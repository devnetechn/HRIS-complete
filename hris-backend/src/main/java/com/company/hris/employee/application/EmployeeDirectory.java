package com.company.hris.employee.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.RateType;
import com.company.hris.employee.domain.EmploymentDetails;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.infrastructure.CompensationRateRepository;
import com.company.hris.employee.infrastructure.EmployeeRepository;
import com.company.hris.employee.infrastructure.EmploymentHistoryRepository;

/**
 * Read-only employee facts for other domains (attendance, leave, payroll), so they never use the
 * employee repositories directly.
 */
@Service
public class EmployeeDirectory {

    private final EmployeeRepository employees;
    private final EmploymentHistoryRepository history;
    private final CompensationRateRepository rates;

    public EmployeeDirectory(EmployeeRepository employees, EmploymentHistoryRepository history,
                             CompensationRateRepository rates) {
        this.employees = employees;
        this.history = history;
        this.rates = rates;
    }

    /** The facts payroll prints and computes with. */
    public record PayrollProfile(UUID id, String employeeNumber, String name, String departmentName,
                                 String positionTitle) {
    }

    /** A compensation rate; {@code effectiveTo} is null while open. */
    public record Rate(RateType type, BigDecimal amount, LocalDate effectiveFrom, LocalDate effectiveTo) {

        public boolean covers(LocalDate date) {
            return !date.isBefore(effectiveFrom) && (effectiveTo == null || !date.isAfter(effectiveTo));
        }
    }

    /** Employees employed on at least one date from {@code from} to {@code to}, by employee number. */
    @Transactional(readOnly = true)
    public List<PayrollProfile> employedDuring(LocalDate from, LocalDate to) {
        return employees.findAll().stream()
                .filter(e -> employedPeriods(e.getId()).stream()
                        .anyMatch(p -> !p.start().isAfter(to) && (p.end() == null || !p.end().isBefore(from))))
                .map(EmployeeDirectory::profile)
                .sorted(java.util.Comparator.comparing(PayrollProfile::employeeNumber))
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<UUID, PayrollProfile> profiles(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employees.findAllById(ids.stream().distinct().toList()).stream()
                .map(EmployeeDirectory::profile)
                .collect(Collectors.toMap(PayrollProfile::id, Function.identity()));
    }

    /** All compensation rates of an employee, oldest first. */
    @Transactional(readOnly = true)
    public List<Rate> rates(UUID employeeId) {
        return rates.findByEmployeeIdOrderByEffectiveFromDesc(employeeId).reversed().stream()
                .map(r -> new Rate(r.getRateType(), r.getAmount(), r.getEffectiveFrom(), r.getEffectiveTo()))
                .toList();
    }

    public record EmployeeRef(UUID id, String employeeNumber, String name) {
    }

    /** An inclusive employment period; {@code end} is null while still employed. */
    public record EmployedPeriod(LocalDate start, LocalDate end) {

        public boolean contains(LocalDate date) {
            return !date.isBefore(start) && (end == null || !date.isAfter(end));
        }
    }

    @Transactional(readOnly = true)
    public Optional<EmployeeRef> find(UUID id) {
        return employees.findById(id).map(EmployeeDirectory::ref);
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID id) {
        return employees.existsById(id);
    }

    /** Looks up employees by number, case-insensitively. Keys of the result are upper case. */
    @Transactional(readOnly = true)
    public Map<String, EmployeeRef> findByNumbers(Collection<String> numbers) {
        List<String> normalized = numbers.stream().map(n -> n.trim().toUpperCase(Locale.ROOT)).distinct().toList();
        if (normalized.isEmpty()) {
            return Map.of();
        }
        return employees.findByEmployeeNumbers(normalized).stream()
                .map(EmployeeDirectory::ref)
                .collect(Collectors.toMap(EmployeeRef::employeeNumber, Function.identity()));
    }

    /** Employees by id; unknown ids are left out. */
    @Transactional(readOnly = true)
    public Map<UUID, EmployeeRef> findAll(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employees.findAllById(ids.stream().distinct().toList()).stream()
                .map(EmployeeDirectory::ref)
                .collect(Collectors.toMap(EmployeeRef::id, Function.identity()));
    }

    /** Employees whose status is active or suspended (not separated or inactive). */
    @Transactional(readOnly = true)
    public List<UUID> currentEmployeeIds() {
        return employees.findIdsByStatusIn(List.of(EmploymentStatus.ACTIVE, EmploymentStatus.SUSPENDED));
    }

    /**
     * Employment periods from the hire, rehire and separation history. The separation date is the
     * last day employed.
     */
    @Transactional(readOnly = true)
    public List<EmployedPeriod> employedPeriods(UUID employeeId) {
        List<EmployedPeriod> periods = new ArrayList<>();
        LocalDate start = null;
        for (Object[] row : history.findEmploymentEvents(employeeId)) {
            EmploymentChangeType type = (EmploymentChangeType) row[0];
            LocalDate date = (LocalDate) row[1];
            if (type == EmploymentChangeType.SEPARATION) {
                if (start != null) {
                    periods.add(new EmployedPeriod(start, date));
                    start = null;
                }
            } else if (start == null) {
                start = date;
            }
        }
        if (start != null) {
            periods.add(new EmployedPeriod(start, null));
        }
        return periods;
    }

    private static PayrollProfile profile(Employee employee) {
        EmploymentDetails d = employee.getEmployment();
        return new PayrollProfile(employee.getId(), employee.getEmployeeNumber(), employee.listName(),
                d.getDepartment().getName(), d.getPosition().getTitle());
    }

    private static EmployeeRef ref(Employee employee) {
        return new EmployeeRef(employee.getId(), employee.getEmployeeNumber(), employee.listName());
    }
}

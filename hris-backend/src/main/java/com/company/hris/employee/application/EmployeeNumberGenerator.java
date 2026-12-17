package com.company.hris.employee.application;

import org.springframework.stereotype.Component;

import com.company.hris.common.settings.SystemSettings;
import com.company.hris.employee.infrastructure.EmployeeRepository;

/** Generates numbers such as EMP-00042 from a database sequence and configurable format. */
@Component
public class EmployeeNumberGenerator {

    private static final int MAX_ATTEMPTS = 1000;

    private final EmployeeRepository employees;
    private final SystemSettings settings;

    public EmployeeNumberGenerator(EmployeeRepository employees, SystemSettings settings) {
        this.employees = employees;
        this.settings = settings;
    }

    /** Skips numbers already taken by manually entered employee numbers. */
    public String next() {
        String prefix = settings.getString("employee.number.prefix", "EMP-");
        int digits = settings.getInt("employee.number.digits", 5);
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String candidate = format(prefix, digits, employees.nextEmployeeNumberSequence());
            if (!employees.existsByEmployeeNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not find a free employee number");
    }

    static String format(String prefix, int digits, long value) {
        return prefix + String.format("%0" + digits + "d", value);
    }
}

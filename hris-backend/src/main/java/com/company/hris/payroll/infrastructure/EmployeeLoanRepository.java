package com.company.hris.payroll.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.payroll.domain.EmployeeLoan;

public interface EmployeeLoanRepository extends JpaRepository<EmployeeLoan, UUID> {

    List<EmployeeLoan> findByEmployeeIdOrderByStartDateDescCreatedAtDesc(UUID employeeId);
}

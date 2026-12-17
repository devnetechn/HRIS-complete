package com.company.hris.payroll.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.payroll.domain.EmployeePayItem;

public interface EmployeePayItemRepository extends JpaRepository<EmployeePayItem, UUID> {

    List<EmployeePayItem> findByEmployeeIdOrderByEffectiveFromDesc(UUID employeeId);
}

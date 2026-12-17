package com.company.hris.employee.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.employee.domain.CompensationRate;

public interface CompensationRateRepository extends JpaRepository<CompensationRate, UUID> {

    List<CompensationRate> findByEmployeeIdOrderByEffectiveFromDesc(UUID employeeId);
}

package com.company.hris.employee.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.employee.domain.EmergencyContact;

public interface EmergencyContactRepository extends JpaRepository<EmergencyContact, UUID> {

    List<EmergencyContact> findByEmployeeIdOrderByPrimaryDescNameAsc(UUID employeeId);

    Optional<EmergencyContact> findByIdAndEmployeeId(UUID id, UUID employeeId);
}

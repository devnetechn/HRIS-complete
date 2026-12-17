package com.company.hris.employee.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.employee.domain.EmployeeDocument;

public interface EmployeeDocumentRepository extends JpaRepository<EmployeeDocument, UUID> {

    List<EmployeeDocument> findByEmployeeIdAndDeletedAtIsNullOrderByUploadedAtDesc(UUID employeeId);

    Optional<EmployeeDocument> findByIdAndEmployeeIdAndDeletedAtIsNull(UUID id, UUID employeeId);
}

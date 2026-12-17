package com.company.hris.employee.infrastructure;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.company.hris.employee.domain.EmployeeDocumentContent;

public interface EmployeeDocumentContentRepository extends JpaRepository<EmployeeDocumentContent, UUID> {
}

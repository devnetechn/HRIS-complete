package com.company.hris.contracts.employee;

import java.time.Instant;
import java.util.UUID;

public record EmployeeDocumentResponse(UUID id, DocumentType documentType, String title, String fileName,
                                       String contentType, long sizeBytes, String uploadedBy, Instant uploadedAt) {
}

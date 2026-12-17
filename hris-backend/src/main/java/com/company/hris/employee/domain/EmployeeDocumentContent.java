package com.company.hris.employee.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "employee_document_contents")
public class EmployeeDocumentContent {

    @Id
    @Column(name = "document_id")
    private UUID documentId;

    @Column(name = "encrypted_content", nullable = false, updatable = false)
    private byte[] encryptedContent;

    protected EmployeeDocumentContent() {
    }

    public EmployeeDocumentContent(UUID documentId, byte[] encryptedContent) {
        this.documentId = documentId;
        this.encryptedContent = encryptedContent;
    }

    public byte[] getEncryptedContent() {
        return encryptedContent;
    }
}

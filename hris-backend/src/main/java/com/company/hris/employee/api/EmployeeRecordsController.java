package com.company.hris.employee.api;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.company.hris.contracts.employee.CompensationRateRequest;
import com.company.hris.contracts.employee.CompensationRateResponse;
import com.company.hris.contracts.employee.DocumentType;
import com.company.hris.contracts.employee.EmergencyContactRequest;
import com.company.hris.contracts.employee.EmergencyContactResponse;
import com.company.hris.contracts.employee.EmployeeDocumentResponse;
import com.company.hris.employee.application.CompensationService;
import com.company.hris.employee.application.EmergencyContactService;
import com.company.hris.employee.application.EmployeeDocumentService;

/** Sub-records of an employee: emergency contacts, compensation and documents. */
@RestController
@RequestMapping("/api/v1/employees/{employeeId}")
public class EmployeeRecordsController {

    private final EmergencyContactService contacts;
    private final CompensationService compensation;
    private final EmployeeDocumentService documents;

    public EmployeeRecordsController(EmergencyContactService contacts, CompensationService compensation,
                                     EmployeeDocumentService documents) {
        this.contacts = contacts;
        this.compensation = compensation;
        this.documents = documents;
    }

    @GetMapping("/emergency-contacts")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public List<EmergencyContactResponse> contacts(@PathVariable UUID employeeId) {
        return contacts.list(employeeId);
    }

    @PostMapping("/emergency-contacts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public EmergencyContactResponse addContact(@PathVariable UUID employeeId,
                                               @Valid @RequestBody EmergencyContactRequest request) {
        return contacts.add(employeeId, request);
    }

    @PutMapping("/emergency-contacts/{contactId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public EmergencyContactResponse updateContact(@PathVariable UUID employeeId, @PathVariable UUID contactId,
                                                  @Valid @RequestBody EmergencyContactRequest request) {
        return contacts.update(employeeId, contactId, request);
    }

    @DeleteMapping("/emergency-contacts/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public void deleteContact(@PathVariable UUID employeeId, @PathVariable UUID contactId) {
        contacts.delete(employeeId, contactId);
    }

    @GetMapping("/compensation")
    @PreAuthorize("hasAuthority('COMPENSATION_READ')")
    public List<CompensationRateResponse> compensation(@PathVariable UUID employeeId) {
        return compensation.list(employeeId);
    }

    @PostMapping("/compensation")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('COMPENSATION_MANAGE')")
    public CompensationRateResponse addRate(@PathVariable UUID employeeId,
                                            @Valid @RequestBody CompensationRateRequest request) {
        return compensation.add(employeeId, request);
    }

    @GetMapping("/documents")
    @PreAuthorize("hasAuthority('EMPLOYEE_DOCUMENT_READ')")
    public List<EmployeeDocumentResponse> documents(@PathVariable UUID employeeId) {
        return documents.list(employeeId);
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_DOCUMENT_MANAGE')")
    public EmployeeDocumentResponse upload(@PathVariable UUID employeeId,
                                           @RequestParam DocumentType documentType,
                                           @RequestParam String title,
                                           @RequestPart("file") MultipartFile file) {
        return documents.upload(employeeId, documentType, title, file);
    }

    @GetMapping("/documents/{documentId}/content")
    @PreAuthorize("hasAuthority('EMPLOYEE_DOCUMENT_READ')")
    public ResponseEntity<byte[]> download(@PathVariable UUID employeeId, @PathVariable UUID documentId) {
        EmployeeDocumentService.DownloadedDocument document = documents.download(employeeId, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(document.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(document.content());
    }

    @DeleteMapping("/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('EMPLOYEE_DOCUMENT_MANAGE')")
    public void deleteDocument(@PathVariable UUID employeeId, @PathVariable UUID documentId) {
        documents.delete(employeeId, documentId);
    }
}

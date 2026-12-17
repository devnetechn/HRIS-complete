package com.company.hris.employee.application;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.crypto.FieldEncryptor;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.employee.DocumentType;
import com.company.hris.contracts.employee.EmployeeDocumentResponse;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.domain.EmployeeDocument;
import com.company.hris.employee.domain.EmployeeDocumentContent;
import com.company.hris.employee.infrastructure.EmployeeDocumentContentRepository;
import com.company.hris.employee.infrastructure.EmployeeDocumentRepository;
import com.company.hris.employee.infrastructure.EmployeeRepository;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/** Employee files, encrypted at rest. Only common office formats are accepted. */
@Service
public class EmployeeDocumentService {

    public static final long MAX_SIZE_BYTES = 20L * 1024 * 1024;

    private enum FileKind {
        PDF("application/pdf", new byte[] {'%', 'P', 'D', 'F'}),
        PNG("image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G'}),
        JPEG("image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
        DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", new byte[] {'P', 'K', 3, 4}),
        XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", new byte[] {'P', 'K', 3, 4});

        final String contentType;
        final byte[] magic;

        FileKind(String contentType, byte[] magic) {
            this.contentType = contentType;
            this.magic = magic;
        }

        static FileKind fromFileName(String fileName) {
            String lower = fileName.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".pdf")) return PDF;
            if (lower.endsWith(".png")) return PNG;
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return JPEG;
            if (lower.endsWith(".docx")) return DOCX;
            if (lower.endsWith(".xlsx")) return XLSX;
            return null;
        }
    }

    public record DownloadedDocument(String fileName, String contentType, byte[] content) {
    }

    private final EmployeeDocumentRepository documents;
    private final EmployeeDocumentContentRepository contents;
    private final EmployeeRepository employees;
    private final FieldEncryptor encryptor;
    private final EmployeeMapper mapper;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;

    public EmployeeDocumentService(EmployeeDocumentRepository documents, EmployeeDocumentContentRepository contents,
                                   EmployeeRepository employees, FieldEncryptor encryptor, EmployeeMapper mapper,
                                   UserDirectory userDirectory, AuditService audit, Clock clock) {
        this.documents = documents;
        this.contents = contents;
        this.employees = employees;
        this.encryptor = encryptor;
        this.mapper = mapper;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<EmployeeDocumentResponse> list(UUID employeeId) {
        if (!employees.existsById(employeeId)) {
            throw new NotFoundException("Employee");
        }
        List<EmployeeDocument> list = documents.findByEmployeeIdAndDeletedAtIsNullOrderByUploadedAtDesc(employeeId);
        Map<UUID, String> usernames = userDirectory.usernames(list.stream().map(EmployeeDocument::getUploadedBy).toList());
        return list.stream().map(d -> mapper.document(d, usernames)).toList();
    }

    @Transactional
    public EmployeeDocumentResponse upload(UUID employeeId, DocumentType type, String title, MultipartFile file) {
        Employee employee = employees.findById(employeeId).orElseThrow(() -> new NotFoundException("Employee"));
        if (type == null) {
            throw new BusinessRuleException("MISSING_FIELD", "Select the document type.");
        }
        if (title == null || title.isBlank() || title.length() > 200) {
            throw new BusinessRuleException("MISSING_FIELD", "Enter a title of at most 200 characters.");
        }
        String fileName = sanitizeFileName(file.getOriginalFilename());
        FileKind kind = FileKind.fromFileName(fileName);
        if (kind == null) {
            throw new BusinessRuleException("UNSUPPORTED_FILE", "Only PDF, JPG, PNG, DOCX and XLSX files are accepted.");
        }
        byte[] bytes = readBytes(file);
        if (bytes.length == 0 || bytes.length > MAX_SIZE_BYTES) {
            throw new BusinessRuleException("FILE_SIZE", "Files must be between 1 byte and 20 MB.");
        }
        if (!startsWith(bytes, kind.magic)) {
            throw new BusinessRuleException("UNSUPPORTED_FILE", "The file content does not match its extension.");
        }

        EmployeeDocument document = documents.saveAndFlush(new EmployeeDocument(employee, type, title.trim(), fileName,
                kind.contentType, bytes.length, sha256(bytes), CurrentUser.idOrNull(), clock.instant()));
        contents.save(new EmployeeDocumentContent(document.getId(), encryptor.encryptBytes(bytes)));

        audit.record(AuditEvent.of("EMPLOYEE_DOCUMENT_UPLOADED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("documentId", document.getId().toString(), "type", type.name(), "fileName", fileName)));
        return mapper.document(document, userDirectory.usernames(List.of(document.getUploadedBy())));
    }

    @Transactional
    public DownloadedDocument download(UUID employeeId, UUID documentId) {
        EmployeeDocument document = documents.findByIdAndEmployeeIdAndDeletedAtIsNull(documentId, employeeId)
                .orElseThrow(() -> new NotFoundException("Document"));
        byte[] encrypted = contents.findById(documentId)
                .orElseThrow(() -> new IllegalStateException("Document content missing for " + documentId))
                .getEncryptedContent();
        byte[] bytes = encryptor.decryptBytes(encrypted);
        if (!sha256(bytes).equals(document.getSha256())) {
            throw new IllegalStateException("Document " + documentId + " failed its integrity check");
        }
        audit.record(AuditEvent.of("EMPLOYEE_DOCUMENT_DOWNLOADED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("documentId", documentId.toString())));
        return new DownloadedDocument(document.getFileName(), document.getContentType(), bytes);
    }

    /** Hides the document; the encrypted content is kept for the retention period. */
    @Transactional
    public void delete(UUID employeeId, UUID documentId) {
        EmployeeDocument document = documents.findByIdAndEmployeeIdAndDeletedAtIsNull(documentId, employeeId)
                .orElseThrow(() -> new NotFoundException("Document"));
        document.markDeleted(CurrentUser.idOrNull(), clock.instant());
        audit.record(AuditEvent.of("EMPLOYEE_DOCUMENT_REMOVED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("documentId", documentId.toString())));
    }

    static String sanitizeFileName(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"<>|:*?]", "_").trim();
        if (name.isEmpty()) {
            throw new BusinessRuleException("UNSUPPORTED_FILE", "The file has no name.");
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static byte[] readBytes(MultipartFile file) {
        if (file.getSize() > MAX_SIZE_BYTES) {
            throw new BusinessRuleException("FILE_SIZE", "Files must be between 1 byte and 20 MB.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read uploaded file", e);
        }
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        return bytes.length >= prefix.length && Arrays.equals(bytes, 0, prefix.length, prefix, 0, prefix.length);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

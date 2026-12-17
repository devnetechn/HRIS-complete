package com.company.hris.attendance.application;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.company.hris.attendance.application.PunchCsvParser.Parsed;
import com.company.hris.attendance.application.PunchCsvParser.Row;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.config.HrisProperties;
import com.company.hris.contracts.attendance.PunchImportResult;
import com.company.hris.contracts.attendance.PunchImportResult.RowError;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.employee.application.EmployeeDirectory.EmployeeRef;
import com.company.hris.security.application.CurrentUser;

/**
 * Imports punches from the template, saved as CSV or as an Excel workbook (first sheet). All-or-nothing: any invalid row rejects the whole file so a
 * half-imported period never reaches the DTR. Punches already stored are skipped, so the same or an
 * overlapping file can be imported again safely.
 */
@Service
public class PunchImportService {

    static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final Instant EARLIEST = Instant.parse("2000-01-01T00:00:00Z");

    private static final String INSERT_PUNCH = """
            insert into attendance_punches
                (id, employee_id, punch_time, punch_type, source, original_value, import_batch_id, recorded_by, recorded_at)
            values (?, ?, ?, ?, 'CSV_IMPORT', ?, ?, ?, ?)
            on conflict (employee_id, punch_time, punch_type, source) do nothing
            """;

    private final JdbcTemplate jdbc;
    private final EmployeeDirectory employees;
    private final AuditService audit;
    private final Clock clock;
    private final ZoneId zone;
    private final TimeLock timeLock;

    public PunchImportService(JdbcTemplate jdbc, EmployeeDirectory employees, AuditService audit, Clock clock,
                              HrisProperties properties, TimeLock timeLock) {
        this.jdbc = jdbc;
        this.employees = employees;
        this.audit = audit;
        this.clock = clock;
        this.zone = properties.timezone();
        this.timeLock = timeLock;
    }

    @Transactional
    public PunchImportResult importFile(MultipartFile file) {
        String fileName = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()
                ? "punches" : file.getOriginalFilename().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (fileName.length() > 255) {
            fileName = fileName.substring(fileName.length() - 255);
        }
        if (file.isEmpty()) {
            throw new BusinessRuleException("INVALID_FILE", "The file is empty.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new BusinessRuleException("INVALID_FILE", "The file is larger than 5 MB. Split it into smaller files.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessRuleException("INVALID_FILE", "The file could not be read.");
        }
        Parsed parsed = PunchSheetReader.isWorkbook(bytes)
                ? PunchCsvParser.parseRows(PunchSheetReader.read(bytes))
                : PunchCsvParser.parse(csvText(bytes));
        List<RowError> errors = new ArrayList<>(parsed.errors());
        Map<String, EmployeeRef> byNumber = employees.findByNumbers(
                parsed.rows().stream().map(Row::employeeNumber).toList());
        Instant latestAllowed = clock.instant().plus(PunchService.FUTURE_TOLERANCE);

        record Punch(UUID employeeId, Instant time, Row row) {
        }
        List<Punch> punches = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int duplicatesInFile = 0;
        for (Row row : parsed.rows()) {
            EmployeeRef employee = byNumber.get(row.employeeNumber());
            Instant time = row.localTime().atZone(zone).toInstant();
            String problem = null;
            if (employee == null) {
                problem = "Employee number " + row.employeeNumber() + " does not exist.";
            } else if (time.isAfter(latestAllowed)) {
                problem = "The punch is in the future.";
            } else if (time.isBefore(EARLIEST)) {
                problem = "The date is before the year 2000.";
            } else {
                // a row already stored would change nothing, so importing the same file again stays safe
                problem = timeLock.lockMessage(employee.id(), time)
                        .filter(locked -> !alreadyImported(employee.id(), time, row.type().name()))
                        .orElse(null);
            }
            if (problem != null) {
                if (errors.size() < PunchCsvParser.MAX_REPORTED_ERRORS) {
                    errors.add(new RowError(row.line(), problem));
                }
                continue;
            }
            if (!seen.add(employee.id() + "|" + time + "|" + row.type())) {
                duplicatesInFile++;
                continue;
            }
            punches.add(new Punch(employee.id(), time, row));
        }
        int totalRows = parsed.rows().size();

        if (!errors.isEmpty()) {
            errors.sort(java.util.Comparator.comparingInt(RowError::line));
            audit.record(AuditEvent.of("PUNCH_IMPORT", AuditOutcome.FAILURE)
                    .details(Map.of("fileName", fileName, "rows", totalRows, "errors", errors.size())));
            return new PunchImportResult(null, fileName, totalRows, 0, 0, false, List.copyOf(errors));
        }

        UUID batchId = UUID.randomUUID();
        UUID userId = CurrentUser.idOrNull();
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        int[][] counts = jdbc.batchUpdate(INSERT_PUNCH, punches, 1000, (statement, punch) -> {
            statement.setObject(1, UUID.randomUUID());
            statement.setObject(2, punch.employeeId());
            statement.setObject(3, OffsetDateTime.ofInstant(punch.time(), ZoneOffset.UTC));
            statement.setString(4, punch.row().type().name());
            statement.setString(5, punch.row().original());
            statement.setObject(6, batchId);
            statement.setObject(7, userId);
            statement.setObject(8, now);
        });
        int inserted = 0;
        for (int[] chunk : counts) {
            for (int count : chunk) {
                if (count < 0) {
                    throw new IllegalStateException("The database did not report insert counts");
                }
                inserted += count;
            }
        }
        int duplicates = totalRows - inserted;
        jdbc.update("""
                        insert into attendance_import_batches
                            (id, file_name, sha256, total_rows, inserted_rows, duplicate_rows, imported_by, imported_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        """, batchId, fileName, sha256(bytes), totalRows, inserted, duplicates, userId, now);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("batchId", batchId.toString());
        details.put("fileName", fileName);
        details.put("rows", totalRows);
        details.put("inserted", inserted);
        details.put("duplicates", duplicates);
        details.put("duplicatesInFile", duplicatesInFile);
        audit.record(AuditEvent.of("PUNCH_IMPORT", AuditOutcome.SUCCESS)
                .entity("PUNCH_IMPORT", batchId)
                .details(details));
        return new PunchImportResult(batchId, fileName, totalRows, inserted, duplicates, true, List.of());
    }

    private static String csvText(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new BusinessRuleException("INVALID_FILE", "The file is not an Excel file or a UTF-8 text CSV. "
                    + "Import the Excel file itself, or in Excel save it as \"CSV UTF-8 (Comma delimited)\".");
        }
    }

    private boolean alreadyImported(UUID employeeId, Instant time, String type) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from attendance_punches
                               where employee_id = ? and punch_time = ? and punch_type = ? and source = 'CSV_IMPORT')
                """, Boolean.class, employeeId, OffsetDateTime.ofInstant(time, ZoneOffset.UTC), type));
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

package com.company.hris.employee.application;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.company.hris.common.crypto.FieldEncryptor;
import com.company.hris.contracts.employee.CompensationRateResponse;
import com.company.hris.contracts.employee.EmergencyContactResponse;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmployeeDocumentResponse;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.employee.EmploymentHistoryResponse;
import com.company.hris.contracts.employee.EmploymentInfoResponse;
import com.company.hris.contracts.employee.GovernmentIdsResponse;
import com.company.hris.employee.domain.CompensationRate;
import com.company.hris.employee.domain.EmergencyContact;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.domain.EmployeeDocument;
import com.company.hris.employee.domain.EmploymentDetails;
import com.company.hris.employee.domain.EmploymentHistoryEntry;
import com.company.hris.employee.domain.GovernmentIdType;
import com.company.hris.employee.domain.PersonalInfo;

/** Entity → response mapping. Call inside a transaction: it navigates lazy associations. */
@Component
public class EmployeeMapper {

    private final FieldEncryptor encryptor;

    public EmployeeMapper(FieldEncryptor encryptor) {
        this.encryptor = encryptor;
    }

    public EmployeeSummaryResponse summary(Employee employee) {
        EmploymentDetails d = employee.getEmployment();
        return new EmployeeSummaryResponse(employee.getId(), employee.getEmployeeNumber(), employee.listName(),
                d.getDepartment().getName(), d.getPosition().getTitle(), d.getEmploymentType(),
                d.getEmploymentStatus(), d.getHireDate());
    }

    public EmployeeDetailResponse detail(Employee employee) {
        PersonalInfo p = employee.personalInfo();
        EmploymentDetails d = employee.getEmployment();
        Employee supervisor = d.getSupervisor();
        EmploymentInfoResponse employment = new EmploymentInfoResponse(
                d.getDepartment().getId(), d.getDepartment().getName(),
                d.getPosition().getId(), d.getPosition().getTitle(),
                supervisor == null ? null : supervisor.getId(),
                supervisor == null ? null : supervisor.listName(),
                d.getEmploymentType(), d.getEmploymentStatus(), d.getHireDate(), d.getRegularizationDate(),
                d.getSeparationDate(), d.getSeparationReason());
        return new EmployeeDetailResponse(employee.getId(), employee.getEmployeeNumber(), p.firstName(),
                p.middleName(), p.lastName(), p.suffix(), employee.listName(), p.birthDate(), p.sex(),
                p.civilStatus(), p.nationality(), p.email(), p.mobileNumber(), p.phoneNumber(), p.addressLine(),
                p.city(), p.province(), p.postalCode(), employment, governmentIds(employee, true),
                employee.getVersion());
    }

    public GovernmentIdsResponse governmentIds(Employee employee, boolean masked) {
        return new GovernmentIdsResponse(
                governmentId(employee, GovernmentIdType.TIN, masked),
                governmentId(employee, GovernmentIdType.SSS, masked),
                governmentId(employee, GovernmentIdType.PHILHEALTH, masked),
                governmentId(employee, GovernmentIdType.PAGIBIG, masked),
                masked);
    }

    private String governmentId(Employee employee, GovernmentIdType type, boolean masked) {
        String digits = encryptor.decrypt(employee.encryptedGovernmentId(type));
        return masked ? type.mask(digits) : type.format(digits);
    }

    public EmploymentHistoryResponse history(EmploymentHistoryEntry entry, Map<UUID, String> usernames) {
        return new EmploymentHistoryResponse(entry.getId(), entry.getChangeType(), entry.getEffectiveDate(),
                entry.getDepartment().getName(), entry.getPosition().getTitle(), entry.getEmploymentType(),
                entry.getEmploymentStatus(), entry.getSupervisor() == null ? null : entry.getSupervisor().listName(),
                entry.getRemarks(), usernames.get(entry.getRecordedBy()), entry.getRecordedAt());
    }

    public EmergencyContactResponse contact(EmergencyContact contact) {
        return new EmergencyContactResponse(contact.getId(), contact.getName(), contact.getRelationship(),
                contact.getPhoneNumber(), contact.getAlternatePhoneNumber(), contact.getAddress(), contact.isPrimary());
    }

    public CompensationRateResponse rate(CompensationRate rate, Map<UUID, String> usernames) {
        return new CompensationRateResponse(rate.getId(), rate.getRateType(), rate.getAmount(),
                rate.getEffectiveFrom(), rate.getEffectiveTo(), rate.getReason(), usernames.get(rate.getRecordedBy()),
                rate.getRecordedAt());
    }

    public EmployeeDocumentResponse document(EmployeeDocument document, Map<UUID, String> usernames) {
        return new EmployeeDocumentResponse(document.getId(), document.getDocumentType(), document.getTitle(),
                document.getFileName(), document.getContentType(), document.getSizeBytes(),
                usernames.get(document.getUploadedBy()), document.getUploadedAt());
    }
}

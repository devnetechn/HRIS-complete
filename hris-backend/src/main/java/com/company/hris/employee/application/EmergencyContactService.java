package com.company.hris.employee.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.employee.EmergencyContactRequest;
import com.company.hris.contracts.employee.EmergencyContactResponse;
import com.company.hris.employee.domain.EmergencyContact;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.infrastructure.EmergencyContactRepository;
import com.company.hris.employee.infrastructure.EmployeeRepository;

@Service
public class EmergencyContactService {

    private final EmergencyContactRepository contacts;
    private final EmployeeRepository employees;
    private final EmployeeMapper mapper;
    private final AuditService audit;

    public EmergencyContactService(EmergencyContactRepository contacts, EmployeeRepository employees,
                                   EmployeeMapper mapper, AuditService audit) {
        this.contacts = contacts;
        this.employees = employees;
        this.mapper = mapper;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<EmergencyContactResponse> list(UUID employeeId) {
        requireEmployee(employeeId);
        return contacts.findByEmployeeIdOrderByPrimaryDescNameAsc(employeeId).stream().map(mapper::contact).toList();
    }

    @Transactional
    public EmergencyContactResponse add(UUID employeeId, EmergencyContactRequest request) {
        Employee employee = employees.findById(employeeId).orElseThrow(() -> new NotFoundException("Employee"));
        List<EmergencyContact> existing = contacts.findByEmployeeIdOrderByPrimaryDescNameAsc(employeeId);
        boolean primary = request.primary() || existing.isEmpty();
        if (primary) {
            clearPrimary(existing, null);
        }
        EmergencyContact contact = new EmergencyContact(employee);
        apply(contact, request, primary);
        contacts.saveAndFlush(contact);
        record("EMERGENCY_CONTACT_ADDED", employeeId, contact.getId());
        return mapper.contact(contact);
    }

    @Transactional
    public EmergencyContactResponse update(UUID employeeId, UUID contactId, EmergencyContactRequest request) {
        EmergencyContact contact = contacts.findByIdAndEmployeeId(contactId, employeeId)
                .orElseThrow(() -> new NotFoundException("Emergency contact"));
        if (request.primary() && !contact.isPrimary()) {
            clearPrimary(contacts.findByEmployeeIdOrderByPrimaryDescNameAsc(employeeId), contactId);
        }
        apply(contact, request, request.primary());
        contacts.flush();
        record("EMERGENCY_CONTACT_UPDATED", employeeId, contactId);
        return mapper.contact(contact);
    }

    @Transactional
    public void delete(UUID employeeId, UUID contactId) {
        EmergencyContact contact = contacts.findByIdAndEmployeeId(contactId, employeeId)
                .orElseThrow(() -> new NotFoundException("Emergency contact"));
        contacts.delete(contact);
        record("EMERGENCY_CONTACT_REMOVED", employeeId, contactId);
    }

    private void clearPrimary(List<EmergencyContact> existing, UUID except) {
        existing.stream().filter(c -> c.isPrimary() && !c.getId().equals(except)).forEach(EmergencyContact::clearPrimary);
        // The partial unique index allows one primary per employee; clear before setting the new one.
        contacts.flush();
    }

    private static void apply(EmergencyContact contact, EmergencyContactRequest r, boolean primary) {
        contact.update(r.name().trim(), r.relationship().trim(), r.phoneNumber().trim(),
                blankToNull(r.alternatePhoneNumber()), blankToNull(r.address()), primary);
    }

    private void record(String action, UUID employeeId, UUID contactId) {
        audit.record(AuditEvent.of(action, AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("contactId", contactId.toString())));
    }

    private void requireEmployee(UUID employeeId) {
        if (!employees.existsById(employeeId)) {
            throw new NotFoundException("Employee");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

package com.company.hris.attendance.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.domain.Holiday;
import com.company.hris.attendance.infrastructure.HolidayRepository;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.attendance.HolidayRequest;
import com.company.hris.contracts.attendance.HolidayResponse;

/**
 * The holiday calendar. Philippine holidays are declared each year by proclamation, so HR enters
 * them; nothing is seeded. Changes are audited because they change computed time records.
 */
@Service
public class HolidayService {

    private final HolidayRepository holidays;
    private final AuditService audit;

    public HolidayService(HolidayRepository holidays, AuditService audit) {
        this.holidays = holidays;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<HolidayResponse> list(int year) {
        return between(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).stream()
                .map(HolidayService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<Holiday> between(LocalDate from, LocalDate to) {
        return holidays.findByDateBetweenOrderByDateAsc(from, to);
    }

    @Transactional
    public HolidayResponse create(HolidayRequest request) {
        requireFreeDate(request.date(), null);
        Holiday holiday = holidays.saveAndFlush(new Holiday(request.date(), request.name(), request.type()));
        record("HOLIDAY_CREATED", holiday);
        return toResponse(holiday);
    }

    @Transactional
    public HolidayResponse update(UUID id, HolidayRequest request) {
        Holiday holiday = holidays.findById(id).orElseThrow(() -> new NotFoundException("Holiday"));
        ConflictException.requireVersion(request.version(), holiday.getVersion());
        requireFreeDate(request.date(), id);
        holiday.update(request.date(), request.name(), request.type());
        holidays.flush();
        record("HOLIDAY_UPDATED", holiday);
        return toResponse(holiday);
    }

    @Transactional
    public void delete(UUID id) {
        Holiday holiday = holidays.findById(id).orElseThrow(() -> new NotFoundException("Holiday"));
        record("HOLIDAY_DELETED", holiday);
        holidays.delete(holiday);
    }

    private void requireFreeDate(LocalDate date, UUID exceptId) {
        holidays.findByDate(date).filter(h -> !h.getId().equals(exceptId)).ifPresent(h -> {
            throw new ConflictException("DUPLICATE_HOLIDAY", date + " is already a holiday (" + h.getName() + ").");
        });
    }

    private void record(String action, Holiday holiday) {
        audit.record(AuditEvent.of(action, AuditOutcome.SUCCESS)
                .entity("HOLIDAY", holiday.getId())
                .details(Map.of("date", holiday.getDate().toString(), "name", holiday.getName(),
                        "type", holiday.getType().name())));
    }

    private static HolidayResponse toResponse(Holiday h) {
        return new HolidayResponse(h.getId(), h.getDate(), h.getName(), h.getType(), h.getVersion());
    }
}

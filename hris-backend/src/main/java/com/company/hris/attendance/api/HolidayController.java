package com.company.hris.attendance.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.attendance.application.HolidayService;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.contracts.attendance.HolidayRequest;
import com.company.hris.contracts.attendance.HolidayResponse;

@RestController
@RequestMapping("/api/v1/holidays")
public class HolidayController {

    private final HolidayService holidays;

    public HolidayController(HolidayService holidays) {
        this.holidays = holidays;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_READ', 'SCHEDULE_MANAGE')")
    public List<HolidayResponse> list(@RequestParam int year) {
        if (year < 2000 || year > 2100) {
            throw new BusinessRuleException("INVALID_YEAR", "Choose a year between 2000 and 2100.");
        }
        return holidays.list(year);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public HolidayResponse create(@Valid @RequestBody HolidayRequest request) {
        return holidays.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public HolidayResponse update(@PathVariable UUID id, @Valid @RequestBody HolidayRequest request) {
        return holidays.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public void delete(@PathVariable UUID id) {
        holidays.delete(id);
    }
}

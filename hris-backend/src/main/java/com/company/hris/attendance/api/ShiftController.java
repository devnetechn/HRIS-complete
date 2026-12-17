package com.company.hris.attendance.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.attendance.application.ShiftService;
import com.company.hris.contracts.attendance.ShiftRequest;
import com.company.hris.contracts.attendance.ShiftResponse;

@RestController
@RequestMapping("/api/v1/shifts")
public class ShiftController {

    private final ShiftService shifts;

    public ShiftController(ShiftService shifts) {
        this.shifts = shifts;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_READ', 'SCHEDULE_MANAGE')")
    public List<ShiftResponse> list() {
        return shifts.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public ShiftResponse create(@Valid @RequestBody ShiftRequest request) {
        return shifts.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public ShiftResponse update(@PathVariable UUID id, @Valid @RequestBody ShiftRequest request) {
        return shifts.update(id, request);
    }
}

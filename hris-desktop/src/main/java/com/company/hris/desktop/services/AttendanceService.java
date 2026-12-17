package com.company.hris.desktop.services;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.company.hris.contracts.attendance.DtrResponse;
import com.company.hris.contracts.attendance.HolidayRequest;
import com.company.hris.contracts.attendance.HolidayResponse;
import com.company.hris.contracts.attendance.ManualPunchRequest;
import com.company.hris.contracts.attendance.PunchImportResult;
import com.company.hris.contracts.attendance.PunchResponse;
import com.company.hris.contracts.attendance.ScheduleAssignmentRequest;
import com.company.hris.contracts.attendance.ScheduleAssignmentResponse;
import com.company.hris.contracts.attendance.ShiftRequest;
import com.company.hris.contracts.attendance.ShiftResponse;
import com.company.hris.contracts.attendance.VoidPunchRequest;
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class AttendanceService {

    private static final TypeReference<List<ShiftResponse>> SHIFTS = new TypeReference<>() {
    };
    private static final TypeReference<List<HolidayResponse>> HOLIDAYS = new TypeReference<>() {
    };
    private static final TypeReference<List<ScheduleAssignmentResponse>> SCHEDULES = new TypeReference<>() {
    };
    private static final TypeReference<List<PunchResponse>> PUNCHES = new TypeReference<>() {
    };

    private final ApiClient api;

    public AttendanceService(ApiClient api) {
        this.api = api;
    }

    public List<ShiftResponse> shifts() {
        return api.get("/api/v1/shifts", Map.of(), SHIFTS);
    }

    public ShiftResponse saveShift(UUID id, ShiftRequest request) {
        return id == null
                ? api.post("/api/v1/shifts", request, ShiftResponse.class)
                : api.put("/api/v1/shifts/" + id, request, ShiftResponse.class);
    }

    public List<HolidayResponse> holidays(int year) {
        return api.get("/api/v1/holidays", Map.of("year", year), HOLIDAYS);
    }

    public HolidayResponse saveHoliday(UUID id, HolidayRequest request) {
        return id == null
                ? api.post("/api/v1/holidays", request, HolidayResponse.class)
                : api.put("/api/v1/holidays/" + id, request, HolidayResponse.class);
    }

    public void deleteHoliday(UUID id) {
        api.delete("/api/v1/holidays/" + id);
    }

    public List<ScheduleAssignmentResponse> schedules(UUID employeeId) {
        return api.get("/api/v1/employees/" + employeeId + "/schedules", Map.of(), SCHEDULES);
    }

    public ScheduleAssignmentResponse assignSchedule(UUID employeeId, ScheduleAssignmentRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/schedules", request, ScheduleAssignmentResponse.class);
    }

    public List<PunchResponse> punches(UUID employeeId, LocalDate from, LocalDate to) {
        return api.get("/api/v1/employees/" + employeeId + "/punches", Map.of("from", from, "to", to), PUNCHES);
    }

    public PunchResponse addPunch(UUID employeeId, ManualPunchRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/punches", request, PunchResponse.class);
    }

    public PunchResponse voidPunch(UUID employeeId, UUID punchId, String reason) {
        return api.post("/api/v1/employees/" + employeeId + "/punches/" + punchId + "/void",
                new VoidPunchRequest(reason), PunchResponse.class);
    }

    public DtrResponse dtr(UUID employeeId, LocalDate from, LocalDate to) {
        return api.get("/api/v1/employees/" + employeeId + "/dtr", Map.of("from", from, "to", to), DtrResponse.class);
    }

    public PunchImportResult importPunches(Path file) {
        return api.upload("/api/v1/attendance/punch-imports", Map.of(), "file", file, PunchImportResult.class);
    }
}

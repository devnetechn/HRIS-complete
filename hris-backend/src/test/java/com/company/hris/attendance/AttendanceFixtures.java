package com.company.hris.attendance;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import com.company.hris.support.TestApi;

/** Builds organization, employee and schedule data through the API, unique per call. */
public final class AttendanceFixtures {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    /** Each test gets its own week, so holiday dates never collide. Hire date is 2024-01-08. */
    private static final AtomicInteger WEEK = new AtomicInteger();

    private AttendanceFixtures() {
    }

    public static String unique(String prefix) {
        return prefix + SEQUENCE.incrementAndGet() + ThreadLocalRandom.current().nextInt(1000, 9999);
    }

    public static LocalDate nextMonday() {
        return LocalDate.of(2024, 1, 15).plusWeeks(WEEK.getAndIncrement());
    }

    public static String createEmployee(TestApi api) throws Exception {
        String code = unique("D");
        String departmentId = api.post("/api/v1/departments", Map.of("code", code, "name", "Department " + code,
                "active", true)).expect(201).text("id");
        String positionId = api.post("/api/v1/positions", Map.of("departmentId", departmentId, "title", "Clerk",
                "active", true)).expect(201).text("id");
        Map<String, Object> personal = new HashMap<>();
        personal.put("firstName", "Juan");
        personal.put("lastName", unique("Cruz"));
        personal.put("birthDate", "1990-05-20");
        personal.put("sex", "MALE");
        personal.put("civilStatus", "SINGLE");
        Map<String, Object> employment = new HashMap<>();
        employment.put("hireDate", "2024-01-08");
        employment.put("departmentId", departmentId);
        employment.put("positionId", positionId);
        employment.put("employmentType", "REGULAR");
        return api.post("/api/v1/employees", Map.of("personal", personal, "employment", employment))
                .expect(201).text("id");
    }

    public static String employeeNumber(TestApi api, String employeeId) throws Exception {
        return api.get("/api/v1/employees/{id}", employeeId).expect(200).text("employeeNumber");
    }

    public static Map<String, Object> dayShift(String code) {
        Map<String, Object> shift = new HashMap<>();
        shift.put("code", code);
        shift.put("name", "Day shift " + code);
        shift.put("startTime", "08:00");
        shift.put("endTime", "17:00");
        shift.put("breakStart", "12:00");
        shift.put("breakMinutes", 60);
        shift.put("graceMinutes", 5);
        shift.put("active", true);
        return shift;
    }

    public static String createDayShift(TestApi api) throws Exception {
        return api.post("/api/v1/shifts", dayShift(unique("DAY"))).expect(201).text("id");
    }

    public static void assign(TestApi api, String employeeId, String shiftId, String from) throws Exception {
        api.post("/api/v1/employees/{id}/schedules", Map.of("shiftId", shiftId,
                "restDays", List.of("SATURDAY", "SUNDAY"), "effectiveFrom", from, "reason", "Initial schedule"),
                employeeId).expect(201);
    }

    public static void punch(TestApi api, String employeeId, String localDateTime, String type) throws Exception {
        api.post("/api/v1/employees/{id}/punches", Map.of("punchTime", localDateTime, "type", type,
                "reason", "Forgot to scan"), employeeId).expect(201);
    }
}

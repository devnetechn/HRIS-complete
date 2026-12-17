package com.company.hris.employee;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import com.company.hris.support.TestApi;

/** Builds unique organization and employee data through the API. */
final class EmployeeFixtures {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private EmployeeFixtures() {
    }

    static String unique(String prefix) {
        return prefix + SEQUENCE.incrementAndGet() + ThreadLocalRandom.current().nextInt(1000, 9999);
    }

    static String randomDigits(int length) {
        StringBuilder digits = new StringBuilder();
        digits.append(ThreadLocalRandom.current().nextInt(1, 10));
        while (digits.length() < length) {
            digits.append(ThreadLocalRandom.current().nextInt(10));
        }
        return digits.toString();
    }

    static String createDepartment(TestApi api) throws Exception {
        String code = unique("D");
        return api.post("/api/v1/departments", Map.of("code", code, "name", "Department " + code, "active", true))
                .expect(201).text("id");
    }

    static String createPosition(TestApi api, String departmentId, String title) throws Exception {
        return api.post("/api/v1/positions", Map.of("departmentId", departmentId, "title", title, "active", true))
                .expect(201).text("id");
    }

    static Map<String, Object> personal(String lastName) {
        Map<String, Object> personal = new LinkedHashMap<>();
        personal.put("firstName", "Maria");
        personal.put("middleName", "Santos");
        personal.put("lastName", lastName);
        personal.put("birthDate", "1992-03-15");
        personal.put("sex", "FEMALE");
        personal.put("civilStatus", "SINGLE");
        personal.put("mobileNumber", "0917 123 4567");
        personal.put("city", "Cebu City");
        personal.put("postalCode", "6000");
        return personal;
    }

    static Map<String, Object> employeeRequest(String departmentId, String positionId, String lastName) {
        Map<String, Object> employment = new HashMap<>();
        employment.put("hireDate", "2024-01-08");
        employment.put("departmentId", departmentId);
        employment.put("positionId", positionId);
        employment.put("employmentType", "PROBATIONARY");
        Map<String, Object> request = new HashMap<>();
        request.put("personal", personal(lastName));
        request.put("employment", employment);
        return request;
    }

    static Map<String, Object> rate(String amount, String effectiveFrom) {
        return Map.of("rateType", "MONTHLY", "amount", amount, "effectiveFrom", effectiveFrom, "reason", "Salary review");
    }

    static LocalDate today() {
        return LocalDate.now(java.time.ZoneId.of("Asia/Manila"));
    }
}

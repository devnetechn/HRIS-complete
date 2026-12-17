package com.company.hris.contracts.org;

import java.util.UUID;

public record DepartmentResponse(UUID id, String code, String name, String description, boolean active,
                                 long activeEmployeeCount, long version) {
}

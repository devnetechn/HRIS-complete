package com.company.hris.contracts.org;

import java.util.UUID;

public record PositionResponse(UUID id, UUID departmentId, String departmentName, String title, String description,
                               boolean active, long activeEmployeeCount, long version) {
}

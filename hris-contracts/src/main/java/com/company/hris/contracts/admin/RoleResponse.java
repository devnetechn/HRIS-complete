package com.company.hris.contracts.admin;

import java.util.List;

/** {@code editable} is false for ADMIN, which always holds every permission. */
public record RoleResponse(String code, String name, String description, boolean editable,
                           List<String> permissions, int activeUsers) {
}

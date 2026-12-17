package com.company.hris.desktop.views.employee;

import java.util.List;

import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.services.OrganizationService;

/** Departments and positions fetched together for forms that assign a position. */
record OrgSnapshot(List<DepartmentResponse> departments, List<PositionResponse> positions) {

    static OrgSnapshot load(OrganizationService organization) {
        return new OrgSnapshot(organization.departments(), organization.positions(null));
    }

    boolean hasActivePosition() {
        return positions.stream().anyMatch(PositionResponse::active);
    }
}

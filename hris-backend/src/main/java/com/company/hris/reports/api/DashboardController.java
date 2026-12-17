package com.company.hris.reports.api;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.contracts.dashboard.DashboardResponse;
import com.company.hris.reports.application.DashboardService;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    /** Every signed-in user; the sections inside follow the user's permissions. */
    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public DashboardResponse dashboard() {
        return service.dashboard();
    }
}

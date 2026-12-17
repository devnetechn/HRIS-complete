package com.company.hris.security.api;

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

import com.company.hris.contracts.admin.CreateUserRequest;
import com.company.hris.contracts.admin.PermissionResponse;
import com.company.hris.contracts.admin.RolePermissionsRequest;
import com.company.hris.contracts.admin.RoleResponse;
import com.company.hris.contracts.admin.TemporaryPasswordResponse;
import com.company.hris.contracts.admin.UpdateUserRequest;
import com.company.hris.contracts.admin.UserActionRequest;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.contracts.admin.UserRolesRequest;
import com.company.hris.security.application.UserAdminService;

@RestController
@RequestMapping("/api/v1")
public class UserAdminController {

    private final UserAdminService service;

    public UserAdminController(UserAdminService service) {
        this.service = service;
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('USER_READ')")
    public List<UserResponse> list() {
        return service.list();
    }

    @GetMapping("/users/{id}")
    @PreAuthorize("hasAuthority('USER_READ')")
    public UserResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public TemporaryPasswordResponse create(@Valid @RequestBody CreateUserRequest request) {
        return service.create(request);
    }

    @PutMapping("/users/{id}")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return service.update(id, request);
    }

    @PutMapping("/users/{id}/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public UserResponse roles(@PathVariable UUID id, @Valid @RequestBody UserRolesRequest request) {
        return service.setRoles(id, request);
    }

    @PostMapping("/users/{id}/disable")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse disable(@PathVariable UUID id, @Valid @RequestBody UserActionRequest request) {
        return service.disable(id, request);
    }

    @PostMapping("/users/{id}/enable")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse enable(@PathVariable UUID id, @Valid @RequestBody UserActionRequest request) {
        return service.enable(id, request);
    }

    @PostMapping("/users/{id}/unlock")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse unlock(@PathVariable UUID id, @Valid @RequestBody UserActionRequest request) {
        return service.unlock(id, request);
    }

    @PostMapping("/users/{id}/reset-password")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public TemporaryPasswordResponse resetPassword(@PathVariable UUID id,
                                                   @Valid @RequestBody UserActionRequest request) {
        return service.resetPassword(id, request);
    }

    @PostMapping("/users/{id}/sign-out")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse signOut(@PathVariable UUID id, @Valid @RequestBody UserActionRequest request) {
        return service.signOutEverywhere(id, request);
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAnyAuthority('USER_READ', 'ROLE_MANAGE')")
    public List<RoleResponse> roles() {
        return service.roles();
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAnyAuthority('USER_READ', 'ROLE_MANAGE')")
    public List<PermissionResponse> permissions() {
        return service.permissions();
    }

    @PutMapping("/roles/{code}/permissions")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public RoleResponse setPermissions(@PathVariable String code, @Valid @RequestBody RolePermissionsRequest request) {
        return service.setPermissions(code, request);
    }
}

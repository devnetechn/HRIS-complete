package com.company.hris.desktop.services;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.company.hris.contracts.admin.CreateUserRequest;
import com.company.hris.contracts.admin.PermissionResponse;
import com.company.hris.contracts.admin.RolePermissionsRequest;
import com.company.hris.contracts.admin.RoleResponse;
import com.company.hris.contracts.admin.TemporaryPasswordResponse;
import com.company.hris.contracts.admin.UpdateUserRequest;
import com.company.hris.contracts.admin.UserActionRequest;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.contracts.admin.UserRolesRequest;
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class UserAdminService {

    /** Account actions that take only a reason. */
    public enum Action {
        DISABLE("disable"), ENABLE("enable"), UNLOCK("unlock"), SIGN_OUT("sign-out");

        final String path;

        Action(String path) {
            this.path = path;
        }
    }

    private static final TypeReference<List<UserResponse>> USERS = new TypeReference<>() {
    };
    private static final TypeReference<List<RoleResponse>> ROLES = new TypeReference<>() {
    };
    private static final TypeReference<List<PermissionResponse>> PERMISSIONS = new TypeReference<>() {
    };

    private final ApiClient api;

    public UserAdminService(ApiClient api) {
        this.api = api;
    }

    public List<UserResponse> users() {
        return api.get("/api/v1/users", Map.of(), USERS);
    }

    public TemporaryPasswordResponse create(CreateUserRequest request) {
        return api.post("/api/v1/users", request, TemporaryPasswordResponse.class);
    }

    public UserResponse update(UUID id, UpdateUserRequest request) {
        return api.put("/api/v1/users/" + id, request, UserResponse.class);
    }

    public UserResponse setRoles(UUID id, UserRolesRequest request) {
        return api.put("/api/v1/users/" + id + "/roles", request, UserResponse.class);
    }

    public UserResponse act(UUID id, Action action, UserActionRequest request) {
        return api.post("/api/v1/users/" + id + "/" + action.path, request, UserResponse.class);
    }

    public TemporaryPasswordResponse resetPassword(UUID id, UserActionRequest request) {
        return api.post("/api/v1/users/" + id + "/reset-password", request, TemporaryPasswordResponse.class);
    }

    public List<RoleResponse> roles() {
        return api.get("/api/v1/roles", Map.of(), ROLES);
    }

    public List<PermissionResponse> permissions() {
        return api.get("/api/v1/permissions", Map.of(), PERMISSIONS);
    }

    public RoleResponse setPermissions(String roleCode, RolePermissionsRequest request) {
        return api.put("/api/v1/roles/" + roleCode + "/permissions", request, RoleResponse.class);
    }
}

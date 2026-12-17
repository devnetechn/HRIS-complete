package com.company.hris.security.application;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.admin.CreateUserRequest;
import com.company.hris.contracts.admin.PermissionResponse;
import com.company.hris.contracts.admin.RolePermissionsRequest;
import com.company.hris.contracts.admin.RoleResponse;
import com.company.hris.contracts.admin.TemporaryPasswordResponse;
import com.company.hris.contracts.admin.UpdateUserRequest;
import com.company.hris.contracts.admin.UserActionRequest;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.contracts.admin.UserRolesRequest;
import com.company.hris.security.domain.Permission;
import com.company.hris.security.domain.Role;
import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.domain.UserSession;
import com.company.hris.security.infrastructure.PermissionRepository;
import com.company.hris.security.infrastructure.RoleRepository;
import com.company.hris.security.infrastructure.UserAccountRepository;
import com.company.hris.security.infrastructure.UserSessionRepository;

/**
 * User accounts and role permissions, managed by administrators. Guards keep at least one active
 * administrator and stop administrators from locking themselves out.
 */
@Service
public class UserAdminService {

    /** No 0/O, 1/l/I: the temporary password is read out or written down. */
    private static final char[] LETTERS = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
    private static final char[] DIGITS = "23456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final UserSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public UserAdminService(UserAccountRepository users, RoleRepository roles, PermissionRepository permissions,
                            UserSessionRepository sessions, PasswordEncoder encoder, PasswordPolicy policy,
                            AuditService audit, JdbcTemplate jdbc, Clock clock) {
        this.users = users;
        this.roles = roles;
        this.permissions = permissions;
        this.sessions = sessions;
        this.encoder = encoder;
        this.policy = policy;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public List<UserResponse> list() {
        return query(null);
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        List<UserResponse> found = query(id);
        if (found.isEmpty()) {
            throw new NotFoundException("User");
        }
        return found.getFirst();
    }

    private List<UserResponse> query(UUID id) {
        Instant now = clock.instant();
        Map<UUID, List<String>> roleCodes = new HashMap<>();
        jdbc.query("""
                SELECT ur.user_id, r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                WHERE (?::uuid IS NULL OR ur.user_id = ?::uuid) ORDER BY r.code
                """, rs -> {
            roleCodes.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getString(2));
        }, id, id);
        return jdbc.query("""
                SELECT u.id, u.username, u.display_name, u.email, u.status, u.locked_until, u.must_change_password,
                       u.last_login_at, u.password_changed_at, u.employee_id, e.employee_number,
                       e.last_name || ', ' || e.first_name AS employee_name, u.created_at, u.version,
                       (SELECT count(*) FROM user_sessions s WHERE s.user_id = u.id AND s.revoked_at IS NULL
                          AND s.expires_at > ?) AS active_sessions
                FROM users u LEFT JOIN employees e ON e.id = u.employee_id
                WHERE (?::uuid IS NULL OR u.id = ?::uuid)
                ORDER BY u.username
                """, (rs, row) -> {
            UUID userId = rs.getObject("id", UUID.class);
            Instant lockedUntil = instant(rs.getTimestamp("locked_until"));
            return new UserResponse(userId, rs.getString("username"), rs.getString("display_name"),
                    rs.getString("email"), "ACTIVE".equals(rs.getString("status")),
                    lockedUntil != null && now.isBefore(lockedUntil), lockedUntil,
                    rs.getBoolean("must_change_password"), instant(rs.getTimestamp("last_login_at")),
                    instant(rs.getTimestamp("password_changed_at")), roleCodes.getOrDefault(userId, List.of()),
                    rs.getObject("employee_id", UUID.class), rs.getString("employee_number"),
                    rs.getString("employee_name"), rs.getInt("active_sessions"),
                    instant(rs.getTimestamp("created_at")), rs.getLong("version"));
        }, Timestamp.from(now), id, id);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> roles() {
        Map<String, Integer> activeUsers = new HashMap<>();
        jdbc.query("""
                SELECT r.code, count(u.id) FROM roles r
                LEFT JOIN user_roles ur ON ur.role_id = r.id
                LEFT JOIN users u ON u.id = ur.user_id AND u.status = 'ACTIVE'
                GROUP BY r.code
                """, rs -> {
            activeUsers.put(rs.getString(1), rs.getInt(2));
        });
        return roles.findAll().stream()
                .sorted((a, b) -> Integer.compare(order(a.getCode()), order(b.getCode())))
                .map(r -> new RoleResponse(r.getCode(), r.getName(), r.getDescription(), !Role.ADMIN.equals(r.getCode()),
                        r.getPermissions().stream().map(Permission::getCode).sorted().toList(),
                        activeUsers.getOrDefault(r.getCode(), 0)))
                .toList();
    }

    private static int order(String code) {
        List<String> known = List.of("ADMIN", "HR", "ACCOUNTING", "SUPERVISOR", "EMPLOYEE");
        int i = known.indexOf(code);
        return i < 0 ? known.size() : i;
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> permissions() {
        return permissions.findAll().stream()
                .sorted((a, b) -> (a.getModule() + a.getCode()).compareTo(b.getModule() + b.getCode()))
                .map(p -> new PermissionResponse(p.getCode(), p.getModule(), p.getDescription()))
                .toList();
    }

    // ------------------------------------------------------------------ changes

    @Transactional
    public TemporaryPasswordResponse create(CreateUserRequest request) {
        String username = AuthenticationService.normalizeUsername(request.username());
        if (users.findByUsername(username).isPresent()) {
            throw new BusinessRuleException("USERNAME_TAKEN", "The username " + username + " is already used.");
        }
        Set<Role> granted = resolveRoles(request.roles());
        requireWithinOwnPermissions(permissionsOf(granted), "grant these roles");
        String temporary = temporaryPassword(username);
        UserAccount account = new UserAccount(username, request.displayName().trim(), encoder.encode(temporary));
        account.updateProfile(request.displayName().trim(), blankToNull(request.email()), request.employeeId());
        account.replaceRoles(granted);
        account = users.saveAndFlush(account);
        audit.record(AuditEvent.of("USER_CREATED", AuditOutcome.SUCCESS).entity("USER", account.getId())
                .details(details("username", username, "roles", codes(granted), "employeeId",
                        request.employeeId())));
        return new TemporaryPasswordResponse(get(account.getId()), temporary);
    }

    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest request) {
        UserAccount account = managed(id, request.version());
        account.updateProfile(request.displayName().trim(), blankToNull(request.email()), request.employeeId());
        users.saveAndFlush(account);
        audit.record(AuditEvent.of("USER_UPDATED", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("displayName", account.getDisplayName(), "email", account.getEmail(),
                        "employeeId", account.getEmployeeId())));
        return get(id);
    }

    @Transactional
    public UserResponse setRoles(UUID id, UserRolesRequest request) {
        UserAccount account = managed(id, request.version());
        Set<Role> granted = resolveRoles(request.roles());
        requireWithinOwnPermissions(permissionsOf(granted), "grant these roles");
        Set<String> before = account.getRoles().stream().map(Role::getCode).collect(Collectors.toCollection(TreeSet::new));
        boolean losesAdmin = before.contains(Role.ADMIN) && granted.stream().noneMatch(r -> Role.ADMIN.equals(r.getCode()));
        if (losesAdmin && id.equals(CurrentUser.idOrNull())) {
            throw new BusinessRuleException("CANNOT_CHANGE_OWN_ADMIN", "You cannot remove your own administrator role.");
        }
        if (losesAdmin && account.isActive()) {
            requireAnotherActiveAdmin(id);
        }
        account.replaceRoles(granted);
        users.saveAndFlush(account);
        audit.record(AuditEvent.of("USER_ROLES_CHANGED", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("before", before, "after", codes(granted))));
        return get(id);
    }

    @Transactional
    public UserResponse disable(UUID id, UserActionRequest request) {
        UserAccount account = managed(id, request.version());
        if (id.equals(CurrentUser.idOrNull())) {
            throw new BusinessRuleException("CANNOT_DISABLE_SELF", "You cannot disable your own account.");
        }
        if (!account.isActive()) {
            return get(id);
        }
        if (account.getRoles().stream().anyMatch(r -> Role.ADMIN.equals(r.getCode()))) {
            requireAnotherActiveAdmin(id);
        }
        account.disable();
        users.saveAndFlush(account);
        int revoked = sessions.revokeAllSessions(id, clock.instant(), UserSession.REVOKED_USER_DISABLED);
        audit.record(AuditEvent.of("USER_DISABLED", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("reason", blankToNull(request.reason()), "sessionsRevoked", revoked)));
        return get(id);
    }

    @Transactional
    public UserResponse enable(UUID id, UserActionRequest request) {
        UserAccount account = managed(id, request.version());
        account.enable();
        users.saveAndFlush(account);
        audit.record(AuditEvent.of("USER_ENABLED", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("reason", blankToNull(request.reason()))));
        return get(id);
    }

    @Transactional
    public UserResponse unlock(UUID id, UserActionRequest request) {
        UserAccount account = managed(id, request.version());
        account.unlock();
        users.saveAndFlush(account);
        audit.record(AuditEvent.of("USER_UNLOCKED", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("reason", blankToNull(request.reason()))));
        return get(id);
    }

    /** A new temporary password; the user is signed out everywhere and must change it at the next sign-in. */
    @Transactional
    public TemporaryPasswordResponse resetPassword(UUID id, UserActionRequest request) {
        UserAccount account = managed(id, request.version());
        if (id.equals(CurrentUser.idOrNull())) {
            throw new BusinessRuleException("USE_CHANGE_PASSWORD", "Change your own password with Change password.");
        }
        String temporary = temporaryPassword(account.getUsername());
        account.resetPassword(encoder.encode(temporary));
        users.saveAndFlush(account);
        int revoked = sessions.revokeAllSessions(id, clock.instant(), UserSession.REVOKED_PASSWORD_RESET);
        audit.record(AuditEvent.of("USER_PASSWORD_RESET", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("reason", blankToNull(request.reason()), "sessionsRevoked", revoked)));
        return new TemporaryPasswordResponse(get(id), temporary);
    }

    @Transactional
    public UserResponse signOutEverywhere(UUID id, UserActionRequest request) {
        managed(id, request.version());
        if (id.equals(CurrentUser.idOrNull())) {
            throw new BusinessRuleException("CANNOT_SIGN_OUT_SELF", "Use Sign out to end your own session.");
        }
        int revoked = sessions.revokeAllSessions(id, clock.instant(), UserSession.REVOKED_BY_ADMIN);
        audit.record(AuditEvent.of("USER_SESSIONS_REVOKED", AuditOutcome.SUCCESS).entity("USER", id)
                .details(details("reason", blankToNull(request.reason()), "sessionsRevoked", revoked)));
        return get(id);
    }

    @Transactional
    public RoleResponse setPermissions(String roleCode, RolePermissionsRequest request) {
        Role role = roles.findByCode(roleCode).orElseThrow(() -> new NotFoundException("Role"));
        if (Role.ADMIN.equals(role.getCode())) {
            throw new BusinessRuleException("ROLE_LOCKED", "The administrator role always has every permission.");
        }
        Map<String, Permission> byCode = permissions.findAll().stream()
                .collect(Collectors.toMap(Permission::getCode, p -> p));
        Set<String> wanted = new TreeSet<>(request.permissions());
        List<String> unknown = wanted.stream().filter(c -> !byCode.containsKey(c)).toList();
        if (!unknown.isEmpty()) {
            throw new BusinessRuleException("UNKNOWN_PERMISSION", "Unknown permission: " + String.join(", ", unknown));
        }
        Set<String> before = role.getPermissions().stream().map(Permission::getCode).collect(Collectors.toCollection(TreeSet::new));
        Set<String> added = new TreeSet<>(wanted);
        added.removeAll(before);
        requireWithinOwnPermissions(added, "give a role these permissions");
        role.replacePermissions(wanted.stream().map(byCode::get).toList());
        roles.saveAndFlush(role);
        Set<String> removed = new TreeSet<>(before);
        removed.removeAll(wanted);
        audit.record(AuditEvent.of("ROLE_PERMISSIONS_CHANGED", AuditOutcome.SUCCESS).entity("ROLE", roleCode)
                .details(details("added", added, "removed", removed)));
        return roles().stream().filter(r -> r.code().equals(roleCode)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ helpers

    private UserAccount account(UUID id, Long version) {
        UserAccount account = users.findById(id).orElseThrow(() -> new NotFoundException("User"));
        ConflictException.requireVersion(version, account.getVersion());
        return account;
    }

    /**
     * An account the current user may manage: one whose permissions are all within the current user's
     * own. Without this, someone allowed to manage users could reset an administrator's password and
     * sign in as the administrator.
     */
    private UserAccount managed(UUID id, Long version) {
        UserAccount account = account(id, version);
        requireWithinOwnPermissions(permissionsOf(account.getRoles()), "manage this account");
        return account;
    }

    private static Set<String> permissionsOf(Collection<Role> granted) {
        Set<String> codes = new TreeSet<>();
        granted.forEach(role -> role.getPermissions().forEach(p -> codes.add(p.getCode())));
        return codes;
    }

    /** Nobody can hand out, or take over, more access than they have. */
    private void requireWithinOwnPermissions(Collection<String> needed, String what) {
        Set<String> own = CurrentUser.get().map(AuthenticatedUser::permissions).orElse(Set.of());
        List<String> missing = needed.stream().filter(code -> !own.contains(code)).sorted().toList();
        if (!missing.isEmpty()) {
            audit.recordIndependently(AuditEvent.of("USER_ADMIN_DENIED", AuditOutcome.DENIED)
                    .details(details("attempted", what, "missingPermissions", missing)));
            throw new BusinessRuleException("EXCEEDS_OWN_PERMISSIONS", "You cannot " + what
                    + ": it needs permissions you do not have (" + String.join(", ", missing) + ").");
        }
    }

    private Set<Role> resolveRoles(Collection<String> requested) {
        Set<Role> resolved = new java.util.HashSet<>();
        for (String code : new TreeSet<>(requested.stream().map(c -> c.trim().toUpperCase(Locale.ROOT)).toList())) {
            resolved.add(roles.findByCode(code)
                    .orElseThrow(() -> new BusinessRuleException("UNKNOWN_ROLE", "Unknown role: " + code)));
        }
        return resolved;
    }

    private void requireAnotherActiveAdmin(UUID exceptUserId) {
        Integer others = jdbc.queryForObject("""
                SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id = u.id
                JOIN roles r ON r.id = ur.role_id
                WHERE r.code = 'ADMIN' AND u.status = 'ACTIVE' AND u.id <> ?
                """, Integer.class, exceptUserId);
        if (others == null || others == 0) {
            throw new BusinessRuleException("LAST_ADMINISTRATOR",
                    "At least one other active administrator must remain.");
        }
    }

    private static List<String> codes(Collection<Role> granted) {
        return granted.stream().map(Role::getCode).sorted().toList();
    }

    private String temporaryPassword(String username) {
        while (true) {
            char[] chars = new char[16];
            for (int i = 0; i < chars.length; i++) {
                char[] pool = i % 4 == 3 ? DIGITS : LETTERS;
                chars[i] = pool[RANDOM.nextInt(pool.length)];
            }
            String candidate = new String(chars, 0, 4) + "-" + new String(chars, 4, 4) + "-"
                    + new String(chars, 8, 4) + "-" + new String(chars, 12, 4);
            if (policy.violations(candidate, username).isEmpty()) {
                return candidate;
            }
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static Map<String, Object> details(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] != null) {
                map.put((String) pairs[i], pairs[i + 1]);
            }
        }
        return map;
    }
}

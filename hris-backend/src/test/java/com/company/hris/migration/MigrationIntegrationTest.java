package com.company.hris.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.company.hris.support.IntegrationTest;

class MigrationIntegrationTest extends IntegrationTest {

    @Autowired
    Flyway flyway;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void allMigrationsApplySuccessfully() {
        MigrationInfo[] applied = flyway.info().applied();
        assertThat(applied).isNotEmpty();
        assertThat(applied).allMatch(info -> info.getState() == MigrationState.SUCCESS);
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void builtInRolesAreSeededAndAdminHoldsEveryPermission() {
        List<String> roles = jdbc.queryForList("select code from roles order by code", String.class);
        assertThat(roles).containsExactly("ACCOUNTING", "ADMIN", "EMPLOYEE", "HR", "PAYROLL", "SUPERVISOR",
                "TIMEKEEPING");

        Integer permissions = jdbc.queryForObject("select count(*) from permissions", Integer.class);
        Integer adminPermissions = jdbc.queryForObject("""
                select count(*) from role_permissions rp join roles r on r.id = rp.role_id where r.code = 'ADMIN'
                """, Integer.class);
        assertThat(adminPermissions).isEqualTo(permissions);
    }

    @Test
    void separateApproverIsOnByDefault() {
        assertThat(jdbc.queryForObject("select require_separate_approver from payroll_settings where id = 1",
                Boolean.class)).isTrue();
    }

    /** Separation of duties (V7): who encodes time, who prepares payroll and who approves it. */
    @Test
    void timeAndPayrollDutiesAreSeparated() {
        assertThat(permissionsOf("TIMEKEEPING")).containsExactly("ATTENDANCE_MANAGE", "ATTENDANCE_READ",
                "EMPLOYEE_READ", "LEAVE_READ", "OVERTIME_APPROVE");
        assertThat(permissionsOf("PAYROLL")).containsExactly("ATTENDANCE_READ", "COMPENSATION_READ", "EMPLOYEE_READ",
                "EMPLOYEE_SENSITIVE_READ", "LEAVE_READ", "PAYROLL_PREPARE", "PAYROLL_READ");
        assertThat(permissionsOf("ACCOUNTING")).containsExactly("ATTENDANCE_READ", "COMPENSATION_READ",
                "EMPLOYEE_READ", "EMPLOYEE_SENSITIVE_READ", "LEAVE_READ", "PAYROLL_APPROVE", "PAYROLL_READ",
                "PAYROLL_SETTINGS");
        List<String> expectedHr = jdbc.queryForList("""
                select code from permissions where module in ('EMPLOYEE', 'LEAVE')
                   or code in ('ATTENDANCE_READ', 'SCHEDULE_MANAGE') order by code
                """, String.class);
        assertThat(permissionsOf("HR")).isEqualTo(expectedHr);
    }

    private List<String> permissionsOf(String role) {
        return jdbc.queryForList("""
                select p.code from role_permissions rp join roles r on r.id = rp.role_id
                join permissions p on p.id = rp.permission_id where r.code = ? order by p.code
                """, String.class, role);
    }

    @Test
    void auditLogRejectsUpdateAndDelete() {
        jdbc.update("insert into audit_logs (action, outcome) values ('TEST_EVENT', 'SUCCESS')");
        assertThatThrownBy(() -> jdbc.update("update audit_logs set action = 'TAMPERED' where action = 'TEST_EVENT'"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from audit_logs where action = 'TEST_EVENT'"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void constraintsRejectInvalidRows() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into users (username, display_name, password_hash, status) values ('x', 'X', 'h', 'ACTIVE')"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "insert into users (username, display_name, password_hash, status) values ('valid.name', 'X', 'h', 'BOGUS')"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "insert into company_profile (id, registered_name) values (2, 'Second Company')"))
                .isInstanceOf(DataAccessException.class);
    }
}

package com.company.hris.desktop.views;

import javafx.scene.control.Button;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.desktop.app.AppEdition;
import com.company.hris.desktop.app.AppEdition.Section;
import com.company.hris.desktop.components.AppHeader;
import com.company.hris.desktop.components.SidebarNav;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.services.AuditLogService;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.services.ReportService;
import com.company.hris.desktop.services.UserAdminService;
import com.company.hris.desktop.views.admin.UsersRolesView;
import com.company.hris.desktop.views.reports.ReportsView;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.views.attendance.AttendanceView;
import com.company.hris.desktop.views.attendance.ShiftsHolidaysView;
import com.company.hris.desktop.views.employee.EmployeesView;
import com.company.hris.desktop.views.leave.LeaveBalancesView;
import com.company.hris.desktop.views.leave.LeaveRequestsView;
import com.company.hris.desktop.views.leave.LeaveTypesView;
import com.company.hris.desktop.views.payroll.EmployeePayView;
import com.company.hris.desktop.views.payroll.PayrollRunsView;
import com.company.hris.desktop.views.payroll.PayrollSetupView;
import com.company.hris.desktop.views.org.OrganizationView;

/** Sidebar + header + content frame shown after sign-in. */
public class MainShell extends BorderPane {

    private final AppHeader header;
    private final StackPane content = new StackPane();

    public MainShell(AppEdition edition, CurrentUserResponse user, String serverDescription,
                     AuditLogService auditLogService,
                     EmployeeService employeeService, OrganizationService organizationService,
                     AttendanceService attendanceService, LeaveService leaveService,
                     PayrollService payrollService, ReportService reportService,
                     UserAdminService userAdminService, Runnable onChangePassword,
                     Runnable onSignOut) {
        getStyleClass().add("app-shell");
        header = new AppHeader(user.displayName(), String.join(", ", user.roles()), onChangePassword, onSignOut);
        content.getStyleClass().add("content-area");

        SidebarNav sidebar = new SidebarNav(edition.displayName(), "Human Resource Information System");
        DashboardView dashboard = new DashboardView(reportService, user, serverDescription);

        sidebar.addSection("Overview");
        Button dashboardItem = sidebar.addItem("Dashboard", () -> show(dashboard));

        boolean readsEmployees = user.hasPermission(PermissionCodes.EMPLOYEE_READ);
        boolean managesOrg = user.hasPermission(PermissionCodes.ORG_MANAGE);
        boolean people = edition.shows(Section.PEOPLE);
        if (people && (readsEmployees || managesOrg)) {
            sidebar.addSection("People");
        }
        if (people && readsEmployees) {
            EmployeesView employees = new EmployeesView(employeeService, organizationService, user, this::show);
            sidebar.addItem("Employees", () -> show(employees));
        }
        if (people && (readsEmployees || managesOrg)) {
            OrganizationView organization = new OrganizationView(organizationService, managesOrg);
            sidebar.addItem("Departments & Positions", () -> show(organization));
        }

        boolean readsAttendance = user.hasPermission(PermissionCodes.ATTENDANCE_READ);
        boolean managesSchedules = user.hasPermission(PermissionCodes.SCHEDULE_MANAGE);
        boolean attendanceShown = edition.shows(Section.ATTENDANCE) && readsAttendance && readsEmployees;
        boolean shiftsShown = edition.shows(Section.SHIFTS) && (readsAttendance || managesSchedules);
        if (attendanceShown || shiftsShown) {
            sidebar.addSection("Time");
        }
        if (attendanceShown) {
            AttendanceView attendance = new AttendanceView(attendanceService, employeeService, payrollService, user);
            sidebar.addItem("Attendance & DTR", () -> show(attendance));
        }
        if (shiftsShown) {
            ShiftsHolidaysView shifts = new ShiftsHolidaysView(attendanceService, managesSchedules);
            sidebar.addItem("Shifts & Holidays", () -> show(shifts));
        }
        if (attendanceShown) {
            sidebar.addUnavailableItem("Fingerprint Scanner", "Needs the scanner brand and model");
        }

        boolean leave = edition.shows(Section.LEAVE);
        boolean readsLeave = leave && user.hasPermission(PermissionCodes.LEAVE_READ);
        boolean managesLeave = leave && user.hasPermission(PermissionCodes.LEAVE_MANAGE);
        if (readsLeave || managesLeave) {
            sidebar.addSection("Leave");
        }
        if (readsLeave) {
            LeaveRequestsView leaveRequests = new LeaveRequestsView(leaveService, employeeService, user);
            sidebar.addItem("Leave Requests", () -> show(leaveRequests));
        }
        if (readsLeave && readsEmployees) {
            LeaveBalancesView leaveBalances = new LeaveBalancesView(leaveService, employeeService, user);
            sidebar.addItem("Leave Balances", () -> show(leaveBalances));
        }
        if (readsLeave || managesLeave) {
            LeaveTypesView leaveTypes = new LeaveTypesView(leaveService, managesLeave);
            sidebar.addItem("Leave Types", () -> show(leaveTypes));
        }

        boolean payrollShown = edition.shows(Section.PAYROLL);
        boolean readsPayroll = payrollShown && user.hasPermission(PermissionCodes.PAYROLL_READ);
        boolean setsUpPayroll = payrollShown && (readsPayroll || user.hasPermission(PermissionCodes.PAYROLL_SETTINGS)
                || user.hasPermission(PermissionCodes.COMPANY_MANAGE));
        if (setsUpPayroll) {
            sidebar.addSection("Payroll");
        }
        if (readsPayroll) {
            PayrollRunsView payrollRuns = new PayrollRunsView(payrollService, employeeService, user, this::show);
            sidebar.addItem("Payroll Runs", () -> show(payrollRuns));
        }
        if (readsPayroll && readsEmployees) {
            EmployeePayView employeePay = new EmployeePayView(payrollService, employeeService, user);
            sidebar.addItem("Loans and Allowances", () -> show(employeePay));
        }
        if (setsUpPayroll) {
            PayrollSetupView payrollSetup = new PayrollSetupView(payrollService, user);
            sidebar.addItem("Payroll Setup", () -> show(payrollSetup));
        }

        if (ReportsView.anyAvailable(user, edition)) {
            sidebar.addSection("Reports");
            ReportsView reports = new ReportsView(reportService, employeeService, payrollService, user, edition);
            sidebar.addItem("Reports", () -> show(reports));
        }

        boolean administration = edition.shows(Section.ADMINISTRATION);
        boolean readsAudit = administration && user.hasPermission(PermissionCodes.AUDIT_READ);
        boolean administersUsers = administration && (user.hasPermission(PermissionCodes.USER_READ)
                || user.hasPermission(PermissionCodes.ROLE_MANAGE));
        if (readsAudit || administersUsers) {
            sidebar.addSection("Administration");
        }
        if (readsAudit) {
            AuditLogView auditLog = new AuditLogView(auditLogService);
            sidebar.addItem("Audit Log", () -> show(auditLog));
        }
        if (administersUsers) {
            UsersRolesView usersRoles = new UsersRolesView(userAdminService, employeeService, user);
            sidebar.addItem("Users & Roles", () -> show(usersRoles));
        }

        BorderPane main = new BorderPane();
        main.setTop(header);
        main.setCenter(content);
        setLeft(sidebar);
        setCenter(main);

        sidebar.select(dashboardItem);
        show(dashboard);
    }

    private void show(View view) {
        header.setTitle(view.title(), view.description());
        content.getChildren().setAll(view.root());
        view.onShow();
    }
}

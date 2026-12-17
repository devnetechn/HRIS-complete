package com.company.hris.desktop.views.attendance;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.UUID;
import java.util.Locale;
import java.util.stream.Collectors;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.attendance.DtrTotals;
import com.company.hris.contracts.attendance.PunchResponse;
import com.company.hris.contracts.attendance.PunchSource;
import com.company.hris.contracts.attendance.ScheduleAssignmentResponse;
import com.company.hris.contracts.attendance.ShiftResponse;
import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/** One employee's daily time record, raw punches and schedule, for a pay period. */
public class AttendanceView implements View {

    private static final ZoneId MANILA = ZoneId.of("Asia/Manila");

    private final AttendanceService service;
    private final EmployeeService employees;
    private final boolean canManagePunches;
    private final boolean canManageSchedules;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final Label employeeLabel = new Label("No employee selected");
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final Button load = new Button("Show");
    private final TabPane tabs = new TabPane();
    private final TableView<DtrDayResponse> dtr =
            Tables.table("No time record", "Choose an employee and a period, then select Show.");
    private final TableView<PunchResponse> punches =
            Tables.table("No punches", "Punches in the period appear here, including voided ones.");
    private final TableView<ScheduleAssignmentResponse> schedules =
            Tables.table("No schedule", "Assign a shift and rest days so the time record can be computed.");
    private final LoadingPane dtrLoading = new LoadingPane(dtr);
    private final LoadingPane punchesLoading = new LoadingPane(punches);
    private final LoadingPane schedulesLoading = new LoadingPane(schedules);
    private final FlowPane totals = new FlowPane(24, 8);
    private final Button addPunch = new Button("Add punch");
    private final Button voidPunch = new Button("Void punch");
    private final Button assignSchedule = new Button("Assign schedule");
    private final Button approveOvertime = new Button("Approve overtime");
    private final Button revokeOvertime = new Button("Remove approval");
    private final PayrollService payroll;
    private final boolean canApproveOvertime;
    private EmployeeSummaryResponse employee;

    public AttendanceView(AttendanceService service, EmployeeService employees, PayrollService payroll,
                          CurrentUserResponse user) {
        this.service = service;
        this.employees = employees;
        this.payroll = payroll;
        this.canApproveOvertime = user.hasPermission(PermissionCodes.OVERTIME_APPROVE);
        this.canManagePunches = user.hasPermission(PermissionCodes.ATTENDANCE_MANAGE);
        this.canManageSchedules = user.hasPermission(PermissionCodes.SCHEDULE_MANAGE);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        LocalDate today = LocalDate.now(MANILA);
        setPeriod(today.getDayOfMonth() <= 15 ? today.withDayOfMonth(1) : today.withDayOfMonth(16),
                today.getDayOfMonth() <= 15 ? today.withDayOfMonth(15) : today.withDayOfMonth(today.lengthOfMonth()));
        from.setPrefWidth(140);
        to.setPrefWidth(140);

        Button choose = new Button("Choose employee");
        choose.getStyleClass().add("button-secondary");
        choose.setOnAction(event -> chooseEmployee());
        Button firstHalf = new Button("1st to 15th");
        firstHalf.getStyleClass().add("button-secondary");
        firstHalf.setOnAction(event -> shiftHalf(true));
        Button secondHalf = new Button("16th to end");
        secondHalf.getStyleClass().add("button-secondary");
        secondHalf.setOnAction(event -> shiftHalf(false));
        load.getStyleClass().add("button-primary");
        load.setOnAction(event -> reload());
        load.setDisable(true);
        employeeLabel.getStyleClass().add("section-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox employeeBar = new HBox(10, employeeLabel, choose, spacer);
        employeeBar.setAlignment(Pos.CENTER_LEFT);
        if (canManagePunches) {
            Button importButton = new Button("Import punches");
            importButton.getStyleClass().add("button-secondary");
            importButton.setOnAction(event -> importPunches());
            employeeBar.getChildren().add(importButton);
        }
        HBox periodBar = new HBox(8, new Label("From"), from, new Label("to"), to, firstHalf, secondHalf, load);
        periodBar.setAlignment(Pos.CENTER_LEFT);
        Label scanner = new Label("Fingerprint scanner: not set up yet. Punches come from Excel or CSV import and manual "
                + "entry until a scanner is connected.");
        scanner.getStyleClass().add("hint");
        scanner.setWrapText(true);
        VBox header = new VBox(10, employeeBar, periodBar, scanner);
        header.getStyleClass().add("panel");

        buildDtrTable();
        buildPunchTable();
        buildScheduleTable();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().add(new Tab("Daily time record", dtrTab()));
        tabs.getTabs().add(new Tab("Punches", punchesTab()));
        tabs.getTabs().add(new Tab("Schedule", scheduleTab()));
        VBox panel = new VBox(tabs);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(tabs, Priority.ALWAYS);
        VBox.setVgrow(panel, Priority.ALWAYS);

        root.getChildren().addAll(notification, header, panel);
        updateButtons();
    }

    // ----- tables -----

    private void buildDtrTable() {
        dtr.getColumns().add(Tables.column("Date", 110, d -> Format.day(d.date())));
        dtr.getColumns().add(Tables.column("Status", 190, AttendanceView::statusText));
        dtr.getColumns().add(Tables.column("Shift", 140, d -> d.shiftCode() == null ? ""
                : d.restDay() ? d.shiftCode() + " (rest day)" : d.shiftCode()));
        dtr.getColumns().add(Tables.column("Time in", 90, d -> Format.time(d.timeIn(), d.date())));
        dtr.getColumns().add(Tables.column("Time out", 90, d -> Format.time(d.timeOut(), d.date())));
        dtr.getColumns().add(Tables.column("Regular", 70, d -> Format.minutes(d.regularMinutes())));
        dtr.getColumns().add(Tables.column("Late", 60, d -> Format.minutes(d.lateMinutes())));
        dtr.getColumns().add(Tables.column("Undertime", 80, d -> Format.minutes(d.undertimeMinutes())));
        dtr.getColumns().add(Tables.column("Overtime", 75, d -> Format.minutes(d.overtimeMinutes())));
        dtr.getColumns().add(Tables.column("Approved OT", 90, d -> Format.minutes(d.approvedOvertimeMinutes())));
        dtr.getColumns().add(Tables.column("Night diff", 80,
                d -> Format.minutes(d.nightRegularMinutes() + d.nightOvertimeMinutes())));
        dtr.getColumns().add(Tables.column("Leave", 90, d -> d.leaveCode() == null ? ""
                : d.leaveCode() + " " + Format.days(d.leaveDays())));
        dtr.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(DtrDayResponse item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("row-muted", "row-warning");
                if (!empty && item != null) {
                    switch (item.status()) {
                        case ABSENT, INCOMPLETE -> getStyleClass().add("row-warning");
                        case REST_DAY, HOLIDAY, ON_LEAVE, NOT_EMPLOYED, NO_SCHEDULE, PENDING ->
                                getStyleClass().add("row-muted");
                        default -> {
                        }
                    }
                }
            }
        });
    }

    private static String statusText(DtrDayResponse day) {
        String text = Format.label(day.status());
        if ((day.status() == DtrStatus.HOLIDAY || day.status() == DtrStatus.HOLIDAY_WORKED) && day.holidayName() != null) {
            return text + ": " + day.holidayName();
        }
        if (day.status() == DtrStatus.INCOMPLETE) {
            return day.timeIn() == null ? "Missing time in" : "Missing time out";
        }
        return text;
    }

    private void buildPunchTable() {
        punches.getColumns().add(Tables.column("Date and time", 170, p -> Format.dateTime(p.punchTime())));
        punches.getColumns().add(Tables.column("Type", 70, p -> Format.label(p.type())));
        punches.getColumns().add(Tables.column("Source", 100, p -> sourceLabel(p.source())));
        punches.getColumns().add(Tables.column("Reason", 180, PunchResponse::reason));
        punches.getColumns().add(Tables.column("Recorded by", 120, PunchResponse::recordedBy));
        punches.getColumns().add(Tables.column("Status", 220, p -> p.voided()
                ? "Voided by " + Format.orDash(p.voidedBy()) + ": " + p.voidReason() : "Counted"));
        punches.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(PunchResponse item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().remove("row-muted");
                if (!empty && item != null && item.voided()) {
                    getStyleClass().add("row-muted");
                }
            }
        });
        punches.getSelectionModel().selectedItemProperty().addListener((obs, old, p) -> updateButtons());
    }

    private void buildScheduleTable() {
        schedules.getColumns().add(Tables.column("Effective from", 110, s -> Format.date(s.effectiveFrom())));
        schedules.getColumns().add(Tables.column("Until", 110,
                s -> s.effectiveTo() == null ? "Current" : Format.date(s.effectiveTo())));
        schedules.getColumns().add(Tables.column("Shift", 200, s -> s.shiftCode() + "  ("
                + Format.time(s.startTime()) + " to " + Format.time(s.endTime()) + ")"));
        schedules.getColumns().add(Tables.column("Rest days", 140, s -> s.restDays().isEmpty() ? "None"
                : s.restDays().stream().map(d -> d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH))
                .collect(Collectors.joining(", "))));
        schedules.getColumns().add(Tables.column("Reason", 180, ScheduleAssignmentResponse::reason));
        schedules.getColumns().add(Tables.column("Recorded by", 120, ScheduleAssignmentResponse::recordedBy));
    }

    private Node dtrTab() {
        totals.getStyleClass().add("totals-bar");
        VBox box = new VBox(10, dtrLoading, totals);
        box.setPadding(new Insets(12, 0, 0, 0));
        if (canApproveOvertime) {
            approveOvertime.getStyleClass().add("button-secondary");
            approveOvertime.setOnAction(event -> approveOvertime());
            revokeOvertime.getStyleClass().add("button-secondary");
            revokeOvertime.setOnAction(event -> revokeOvertime());
            Label hint = new Label("Payroll pays only approved overtime, never more than the time record shows.");
            hint.getStyleClass().add("hint");
            HBox bar = new HBox(8, approveOvertime, revokeOvertime, hint);
            bar.getStyleClass().add("toolbar");
            box.getChildren().addFirst(bar);
            dtr.getSelectionModel().selectedItemProperty().addListener((obs, old, day) -> updateButtons());
        }
        VBox.setVgrow(dtrLoading, Priority.ALWAYS);
        return box;
    }

    private Node punchesTab() {
        addPunch.getStyleClass().add("button-primary");
        addPunch.setOnAction(event -> addPunch());
        voidPunch.getStyleClass().add("button-secondary");
        voidPunch.setOnAction(event -> voidPunch());
        return tabBody(punchesLoading, canManagePunches, addPunch, voidPunch);
    }

    private Node scheduleTab() {
        assignSchedule.getStyleClass().add("button-primary");
        assignSchedule.setOnAction(event -> assignSchedule());
        return tabBody(schedulesLoading, canManageSchedules, assignSchedule);
    }

    private static Node tabBody(Node table, boolean showActions, Button... actions) {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12, 0, 0, 0));
        if (showActions) {
            HBox bar = new HBox(8, actions);
            bar.getStyleClass().add("toolbar");
            box.getChildren().add(bar);
        }
        box.getChildren().add(table);
        VBox.setVgrow(table, Priority.ALWAYS);
        return box;
    }

    // ----- actions -----

    private void chooseEmployee() {
        new EmployeePickerDialog(window(), employees, null, "Select employee", false).showAndWait()
                .ifPresent(selected -> {
                    employee = selected;
                    employeeLabel.setText(selected.fullName() + "   " + selected.employeeNumber());
                    load.setDisable(false);
                    updateButtons();
                    reload();
                });
    }

    private void shiftHalf(boolean firstHalf) {
        LocalDate base;
        try {
            base = Forms.date(from);
        } catch (IllegalArgumentException e) {
            base = null;
        }
        if (base == null) {
            base = LocalDate.now(MANILA);
        }
        setPeriod(firstHalf ? base.withDayOfMonth(1) : base.withDayOfMonth(16),
                firstHalf ? base.withDayOfMonth(15) : base.withDayOfMonth(base.lengthOfMonth()));
        if (employee != null) {
            reload();
        }
    }

    private void setPeriod(LocalDate start, LocalDate end) {
        from.setValue(start);
        to.setValue(end);
    }

    private void reload() {
        if (employee == null) {
            return;
        }
        LocalDate start;
        LocalDate end;
        try {
            start = Forms.date(from);
            end = Forms.date(to);
        } catch (IllegalArgumentException e) {
            notification.show(NotificationBar.Kind.ERROR, e.getMessage());
            return;
        }
        if (start == null || end == null) {
            notification.show(NotificationBar.Kind.ERROR, "Enter both dates of the period.");
            return;
        }
        notification.hide();
        var id = employee.id();
        dtrLoading.setLoading(true);
        FxAsync.run(() -> service.dtr(id, start, end), this::showDtr, error -> {
            dtrLoading.setLoading(false);
            dtr.getItems().clear();
            totals.getChildren().clear();
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
        punchesLoading.setLoading(true);
        FxAsync.run(() -> service.punches(id, start, end), list -> {
            punchesLoading.setLoading(false);
            punches.getItems().setAll(list);
        }, error -> {
            punchesLoading.setLoading(false);
            punches.getItems().clear();
        });
        schedulesLoading.setLoading(true);
        FxAsync.run(() -> service.schedules(id), list -> {
            schedulesLoading.setLoading(false);
            schedules.getItems().setAll(list);
        }, error -> {
            schedulesLoading.setLoading(false);
            schedules.getItems().clear();
        });
    }

    private void showDtr(DtrResponse response) {
        dtrLoading.setLoading(false);
        dtr.getItems().setAll(response.days());
        DtrTotals t = response.totals();
        totals.getChildren().setAll(
                total("Days present", String.valueOf(t.daysPresent())),
                total("Absent", String.valueOf(t.daysAbsent())),
                total("Incomplete", String.valueOf(t.daysIncomplete())),
                total("Rest days worked", String.valueOf(t.restDaysWorked())),
                total("Holidays worked", String.valueOf(t.holidaysWorked())),
                total("Regular hours", orZero(t.regularMinutes())),
                total("Late", orZero(t.lateMinutes())),
                total("Undertime", orZero(t.undertimeMinutes())),
                total("Overtime", orZero(t.overtimeMinutes())),
                total("Night diff", orZero(t.nightRegularMinutes() + t.nightOvertimeMinutes())),
                total("Paid leave", Format.days(t.paidLeaveDays())),
                total("Unpaid leave", Format.days(t.unpaidLeaveDays())));
        boolean unscheduled = response.days().stream().anyMatch(d -> d.status() == DtrStatus.NO_SCHEDULE);
        if (unscheduled) {
            notification.show(NotificationBar.Kind.WARNING, "Some days have no schedule, so hours cannot be "
                    + "computed for them. Assign a schedule on the Schedule tab.");
        }
    }

    private static String orZero(int minutes) {
        return minutes == 0 ? "0:00" : Format.minutes(minutes);
    }

    private static Node total(String label, String value) {
        Label name = new Label(label);
        name.getStyleClass().add("total-label");
        Label amount = new Label(value);
        amount.getStyleClass().add("total-value");
        return new VBox(2, name, amount);
    }

    private void addPunch() {
        LocalDate start = from.getValue() == null ? LocalDate.now(MANILA) : from.getValue();
        new ManualPunchDialog(window(), service, employee.id(), employee.fullName(), start).showAndWait()
                .ifPresent(punch -> {
                    reload();
                    notification.show(NotificationBar.Kind.SUCCESS, "Punch added for "
                            + Format.dateTime(punch.punchTime()) + ".");
                });
    }

    private void voidPunch() {
        PunchResponse selected = punches.getSelectionModel().getSelectedItem();
        if (selected == null || selected.voided()) {
            return;
        }
        new VoidPunchDialog(window(), service, employee.id(), selected).showAndWait().ifPresent(punch -> {
            reload();
            notification.show(NotificationBar.Kind.SUCCESS, "Punch voided.");
        });
    }

    private void assignSchedule() {
        FxAsync.run(service::shifts, all -> {
            List<ShiftResponse> active = all.stream().filter(ShiftResponse::active).toList();
            if (active.isEmpty()) {
                notification.show(NotificationBar.Kind.WARNING,
                        "There are no active shifts. Create one under Shifts & Holidays first.");
                return;
            }
            ScheduleAssignmentResponse current = schedules.getItems().isEmpty() ? null : schedules.getItems().getFirst();
            new ScheduleDialog(window(), service, employee.id(), active, current).showAndWait().ifPresent(saved -> {
                reload();
                notification.show(NotificationBar.Kind.SUCCESS, "Schedule " + saved.shiftCode() + " assigned from "
                        + Format.date(saved.effectiveFrom()) + ".");
            });
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void approveOvertime() {
        DtrDayResponse day = dtr.getSelectionModel().getSelectedItem();
        if (day == null || employee == null) {
            return;
        }
        new OvertimeDialog(window(), payroll, employee, day).showAndWait().ifPresent(approved -> {
            reload();
            notification.show(NotificationBar.Kind.SUCCESS, Format.minutes(approved.approvedMinutes())
                    + " overtime approved for " + Format.date(approved.workDate()) + ".");
        });
    }

    private void revokeOvertime() {
        DtrDayResponse day = dtr.getSelectionModel().getSelectedItem();
        if (day == null || employee == null || !com.company.hris.desktop.components.Dialogs.confirm(window(),
                "Remove overtime approval", "Remove the overtime approval of " + Format.date(day.date())
                        + "? Payroll computed after this will not pay that overtime.", "Remove")) {
            return;
        }
        UUID employeeId = employee.id();
        FxAsync.run(() -> {
            payroll.revokeOvertime(employeeId, day.date());
            return true;
        }, done -> {
            reload();
            notification.show(NotificationBar.Kind.SUCCESS, "Overtime approval removed.");
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void importPunches() {
        new PunchImportDialog(window(), service).showAndWait().ifPresent(imported -> {
            if (imported) {
                reload();
            }
        });
    }

    private void updateButtons() {
        boolean none = employee == null;
        addPunch.setDisable(none);
        assignSchedule.setDisable(none);
        PunchResponse selected = punches.getSelectionModel().getSelectedItem();
        voidPunch.setDisable(none || selected == null || selected.voided());
        DtrDayResponse day = dtr.getSelectionModel().getSelectedItem();
        approveOvertime.setDisable(none || day == null || day.overtimeMinutes() == 0);
        revokeOvertime.setDisable(none || day == null || day.approvedOvertimeMinutes() == 0);
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Attendance & DTR";
    }

    @Override
    public String description() {
        return "Daily time records computed from punches, shifts, holidays and approved leave";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        reload();
    }

    /** Imports of Excel and CSV files share one stored source, so the screen names it for both. */
    static String sourceLabel(PunchSource source) {
        return source == PunchSource.CSV_IMPORT ? "File import" : Format.label(source);
    }
}

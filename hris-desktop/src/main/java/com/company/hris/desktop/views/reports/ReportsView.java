package com.company.hris.desktop.views.reports;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.contracts.reports.ReportColumn;
import com.company.hris.contracts.reports.ReportResponse;
import com.company.hris.desktop.app.AppEdition;
import com.company.hris.desktop.components.EmptyState;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.services.ReportService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/**
 * Report picker on the left; the chosen report's filters, a preview and the Excel and PDF exports on
 * the right. The list shows only reports the user may run; the server checks again on every request.
 */
public class ReportsView implements View {

    /** Which filters a report takes. */
    enum Inputs { MASTERLIST, RANGE, EMPLOYEE_RANGE, LEAVE, RUN, CONTRIBUTIONS, YEAR, AUDIT }

    record Report(String code, String group, String name, String description, String permission, Inputs inputs) {
    }

    /** True when the user may run at least one report. */
    public static boolean anyAvailable(CurrentUserResponse user, AppEdition edition) {
        return !offered(user, edition).isEmpty();
    }

    /** Reports of this application's groups that the user may run, in list order. */
    static List<Report> offered(CurrentUserResponse user, AppEdition edition) {
        return REPORTS.stream()
                .filter(r -> edition.reportGroups().contains(r.group()) && user.hasPermission(r.permission()))
                .toList();
    }

    static final List<Report> REPORTS = List.of(
            new Report("employees", "People", "Employee masterlist",
                    "Every employee with department, position, status and dates. Rates appear only for users "
                            + "allowed to see compensation.", PermissionCodes.EMPLOYEE_READ, Inputs.MASTERLIST),
            new Report("leave", "People", "Leave report",
                    "Leave requests that overlap the chosen dates.", PermissionCodes.LEAVE_READ, Inputs.LEAVE),
            new Report("attendance-summary", "Attendance", "Attendance summary",
                    "Days present and absent, late, undertime and overtime per employee. Up to 93 days.",
                    PermissionCodes.ATTENDANCE_READ, Inputs.RANGE),
            new Report("dtr", "Attendance", "Daily time record",
                    "One employee's day-by-day record with a signature line. Up to 31 days.",
                    PermissionCodes.ATTENDANCE_READ, Inputs.EMPLOYEE_RANGE),
            new Report("late-undertime", "Attendance", "Late and undertime",
                    "Every day someone came in late or left early. Up to 93 days.",
                    PermissionCodes.ATTENDANCE_READ, Inputs.RANGE),
            new Report("overtime", "Attendance", "Overtime",
                    "Overtime worked, approved and not approved. Up to 93 days.",
                    PermissionCodes.ATTENDANCE_READ, Inputs.RANGE),
            new Report("time-changes", "Attendance", "Time changes",
                    "Every punch added or voided and every overtime approval or revocation, with who and why. "
                            + "Up to 93 days.", PermissionCodes.ATTENDANCE_READ, Inputs.RANGE),
            new Report("payroll-register", "Payroll", "Payroll register",
                    "Each employee's earnings, deductions and net pay for one payroll.",
                    PermissionCodes.PAYROLL_READ, Inputs.RUN),
            new Report("payroll-summary", "Payroll", "Payroll summary",
                    "One payroll's totals by earning, deduction and contribution.",
                    PermissionCodes.PAYROLL_READ, Inputs.RUN),
            new Report("contributions", "Payroll", "Government contributions",
                    "SSS, PhilHealth or Pag-IBIG shares for a month, from finalized payrolls.",
                    PermissionCodes.PAYROLL_READ, Inputs.CONTRIBUTIONS),
            new Report("payroll-expenses", "Payroll", "Monthly payroll expenses",
                    "Gross pay, employer contributions and net pay by month, from finalized payrolls.",
                    PermissionCodes.PAYROLL_READ, Inputs.YEAR),
            new Report("thirteenth-month", "Payroll", "13th month pay",
                    "Basic salary earned in the year divided by 12, from finalized payrolls. "
                            + "A computation for checking; pay it as a one-time item.",
                    PermissionCodes.PAYROLL_READ, Inputs.YEAR),
            new Report("audit", "Administration", "Audit log",
                    "Security and data-change events. Up to one year.", PermissionCodes.AUDIT_READ, Inputs.AUDIT));

    private static final List<String> STATUSES = List.of("CURRENT", "", "ACTIVE", "SUSPENDED", "RESIGNED",
            "TERMINATED", "END_OF_CONTRACT", "RETIRED");

    private final ReportService reports;
    private final EmployeeService employees;
    private final PayrollService payroll;
    private final HBox root = new HBox(16);
    private final NotificationBar notification = new NotificationBar();
    private final Label reportName = new Label();
    private final Label reportDescription = new Label();
    private final GridPane inputs = Forms.grid();
    private final Label resultTitle = new Label();
    private final Label resultSubtitle = new Label();
    private final Label resultNotes = new Label();
    private final TableView<List<String>> table = new TableView<>();
    private final LoadingPane loading;
    private final Button preview = new Button("Preview");
    private final Button excel = new Button("Export Excel");
    private final Button pdf = new Button("Export PDF");

    // filter controls, reused between reports so choices are kept
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final ComboBox<String> employmentStatus = Forms.combo(STATUSES,
            s -> s.equals("CURRENT") ? "Active and suspended" : s.isEmpty() ? "All employees" : Format.label(s));
    private final ComboBox<String> leaveStatus = Forms.combo(List.of("", "PENDING", "APPROVED", "REJECTED",
            "CANCELLED"), s -> s.isEmpty() ? "Any status" : Format.label(s));
    private final ComboBox<PayrollRunResponse> run = Forms.combo(List.of(), ReportsView::runLabel);
    private final ComboBox<String> contributionType = Forms.combo(List.of("SSS", "PHILHEALTH", "PAGIBIG"),
            t -> switch (t) {
                case "SSS" -> "SSS";
                case "PHILHEALTH" -> "PhilHealth";
                default -> "Pag-IBIG";
            });
    private final ComboBox<Month> month = Forms.combo(List.of(Month.values()),
            m -> m.getDisplayName(TextStyle.FULL, Locale.ENGLISH));
    private final Spinner<Integer> year = new Spinner<>(2000, 2100, LocalDate.now().getYear());
    private final TextField auditAction = Forms.text("Any action, e.g. LOGIN");
    private final TextField auditUser = Forms.text("Any user");
    private final Label employeeLabel = new Label("No employee selected");
    private EmployeeSummaryResponse employee;

    private Report current;
    private boolean runsLoaded;
    private List<String> totalsRow;

    public ReportsView(ReportService reports, EmployeeService employees, PayrollService payroll,
                       CurrentUserResponse user, AppEdition edition) {
        this.reports = reports;
        this.employees = employees;
        this.payroll = payroll;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        LocalDate today = LocalDate.now();
        from.setValue(today.withDayOfMonth(1));
        to.setValue(today);
        employmentStatus.setValue("CURRENT");
        leaveStatus.setValue("");
        contributionType.setValue("SSS");
        month.setValue(today.getMonth());
        year.setEditable(true);
        year.setPrefWidth(110);

        VBox picker = new VBox(2);
        picker.getStyleClass().addAll("panel", "report-picker");
        picker.setPrefWidth(250);
        picker.setMinWidth(230);
        ToggleGroup group = new ToggleGroup();
        String lastGroup = null;
        ToggleButton first = null;
        for (Report report : offered(user, edition)) {
            if (!report.group().equals(lastGroup)) {
                Label heading = new Label(report.group().toUpperCase(Locale.ROOT));
                heading.getStyleClass().add("report-group");
                picker.getChildren().add(heading);
                lastGroup = report.group();
            }
            ToggleButton item = new ToggleButton(report.name());
            item.getStyleClass().add("report-item");
            item.setMaxWidth(Double.MAX_VALUE);
            item.setToggleGroup(group);
            item.setOnAction(event -> {
                item.setSelected(true);
                choose(report);
            });
            picker.getChildren().add(item);
            if (first == null) {
                first = item;
            }
        }
        ScrollPane pickerScroll = new ScrollPane(picker);
        pickerScroll.setFitToWidth(true);
        pickerScroll.getStyleClass().add("form-scroll");
        pickerScroll.setMinWidth(240);
        pickerScroll.setPrefWidth(260);

        reportName.getStyleClass().add("section-title");
        reportDescription.getStyleClass().add("text-muted");
        reportDescription.setWrapText(true);
        preview.getStyleClass().add("button-primary");
        excel.getStyleClass().add("button-secondary");
        pdf.getStyleClass().add("button-secondary");
        preview.setOnAction(event -> runPreview());
        excel.setOnAction(event -> export("xlsx"));
        pdf.setOnAction(event -> export("pdf"));
        HBox actions = new HBox(8, preview, excel, pdf);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox filters = new VBox(10, reportName, reportDescription, inputs, actions);
        filters.getStyleClass().add("panel");

        resultTitle.getStyleClass().add("section-title");
        resultSubtitle.getStyleClass().add("text-muted");
        resultSubtitle.setWrapText(true);
        resultNotes.getStyleClass().add("hint");
        resultNotes.setWrapText(true);
        table.setPlaceholder(new EmptyState("No preview yet", "Choose the filters and select Preview."));
        table.setRowFactory(t -> new TableRow<>() {
            @Override
            protected void updateItem(List<String> item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().remove("row-total");
                if (!empty && item != null && item == totalsRow) {
                    getStyleClass().add("row-total");
                }
            }
        });
        loading = new LoadingPane(table);
        VBox.setVgrow(loading, Priority.ALWAYS);
        VBox result = new VBox(8, resultTitle, resultSubtitle, loading, resultNotes);
        VBox.setVgrow(result, Priority.ALWAYS);

        VBox right = new VBox(12, notification, filters, result);
        HBox.setHgrow(right, Priority.ALWAYS);
        root.getChildren().addAll(pickerScroll, right);

        if (first == null) {
            right.getChildren().setAll(new EmptyState("No reports available",
                    "Your roles do not include permission to run any report."));
        } else {
            first.setSelected(true);
            choose(REPORTS.stream().filter(r -> user.hasPermission(r.permission())).findFirst().orElseThrow());
        }
    }

    private static String runLabel(PayrollRunResponse r) {
        return Format.dateRange(r.startDate(), r.endDate()) + "   " + Format.label(r.status());
    }

    // ----- choosing a report and its filters

    private void choose(Report report) {
        current = report;
        reportName.setText(report.name());
        reportDescription.setText(report.description());
        inputs.getChildren().clear();
        switch (report.inputs()) {
            case MASTERLIST -> Forms.add(inputs, 0, 0, "Employees", employmentStatus);
            case RANGE -> range(0);
            case EMPLOYEE_RANGE -> {
                Button chooseEmployee = new Button("Choose...");
                chooseEmployee.getStyleClass().add("button-secondary");
                chooseEmployee.setOnAction(event -> pickEmployee());
                HBox box = new HBox(8, employeeLabel, chooseEmployee);
                box.setAlignment(Pos.CENTER_LEFT);
                Forms.wide(inputs, 0, "Employee", box);
                range(1);
            }
            case LEAVE -> {
                range(0);
                Forms.add(inputs, 1, 0, "Status", leaveStatus);
            }
            case RUN -> {
                Forms.wide(inputs, 0, "Payroll", run);
                run.setMaxWidth(420);
                loadRuns();
            }
            case CONTRIBUTIONS -> {
                Forms.add(inputs, 0, 0, "Agency", contributionType);
                HBox when = new HBox(8, month, year);
                Forms.add(inputs, 0, 1, "Month", when);
            }
            case YEAR -> Forms.add(inputs, 0, 0, "Year", year);
            case AUDIT -> {
                range(0);
                Forms.add(inputs, 1, 0, "Action", auditAction);
                Forms.add(inputs, 1, 1, "User", auditUser);
            }
        }
        clearResult();
    }

    private void range(int row) {
        Forms.add(inputs, row, 0, "From", from);
        Forms.add(inputs, row, 1, "To", to);
    }

    private void pickEmployee() {
        new EmployeePickerDialog(window(), employees, null, "Select employee", false).showAndWait()
                .ifPresent(selected -> {
                    employee = selected;
                    employeeLabel.setText(selected.fullName() + "   " + selected.employeeNumber());
                });
    }

    private void loadRuns() {
        if (runsLoaded) {
            return;
        }
        FxAsync.run(() -> payroll.runs(null, null), runs -> {
            List<PayrollRunResponse> usable = new ArrayList<>(runs.stream()
                    .filter(r -> r.status() != PayrollStatus.CANCELLED && r.computedAt() != null).toList());
            usable.sort(Comparator.comparing(PayrollRunResponse::startDate).reversed());
            run.getItems().setAll(usable);
            if (!usable.isEmpty() && run.getValue() == null) {
                run.setValue(usable.getFirst());
            }
            runsLoaded = true;
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    /** The chosen filters as query parameters; throws IllegalArgumentException when one is missing. */
    Map<String, Object> parameters() {
        Map<String, Object> p = new LinkedHashMap<>();
        switch (current.inputs()) {
            case MASTERLIST -> p.put("status", employmentStatus.getValue());
            case RANGE -> dates(p);
            case EMPLOYEE_RANGE -> {
                if (employee == null) {
                    throw new IllegalArgumentException("Choose the employee.");
                }
                p.put("employeeId", employee.id());
                dates(p);
            }
            case LEAVE -> {
                dates(p);
                p.put("status", leaveStatus.getValue());
            }
            case RUN -> {
                PayrollRunResponse chosen = Forms.required(run.getValue(), "Choose the payroll.");
                p.put("runId", chosen.id());
            }
            case CONTRIBUTIONS -> {
                p.put("month", YearMonth.of(year.getValue(), month.getValue()));
                p.put("type", contributionType.getValue());
            }
            case YEAR -> p.put("year", year.getValue());
            case AUDIT -> {
                dates(p);
                p.put("action", Forms.read(auditAction));
                p.put("actor", Forms.read(auditUser));
            }
        }
        return p;
    }

    private void dates(Map<String, Object> p) {
        LocalDate start = Forms.required(Forms.date(from), "Choose the first date.");
        LocalDate end = Forms.required(Forms.date(to), "Choose the last date.");
        p.put("from", start);
        p.put("to", end);
    }

    // ----- preview and export

    private void runPreview() {
        Map<String, Object> p;
        try {
            p = parameters();
        } catch (IllegalArgumentException e) {
            notification.show(NotificationBar.Kind.WARNING, e.getMessage());
            return;
        }
        Report report = current;
        notification.hide();
        loading.setLoading(true);
        setBusy(true);
        FxAsync.run(() -> reports.preview(report.code(), p), response -> {
            loading.setLoading(false);
            setBusy(false);
            if (report == current) {
                show(response);
            }
        }, error -> {
            loading.setLoading(false);
            setBusy(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void show(ReportResponse response) {
        resultTitle.setText(response.title() + "   " + response.rows().size() + " row(s)");
        resultSubtitle.setText(String.join("\n", response.subtitle()));
        resultNotes.setText(String.join("\n", response.notes()));
        table.getColumns().clear();
        List<ReportColumn> columns = response.columns();
        for (int c = 0; c < columns.size(); c++) {
            int index = c;
            ReportColumn column = columns.get(c);
            TableColumn<List<String>, String> tc = new TableColumn<>(column.header());
            tc.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().get(index)));
            tc.setPrefWidth(width(column, response, index));
            tc.setSortable(false);
            if (column.numeric()) {
                tc.getStyleClass().add("amount-cell");
            }
            table.getColumns().add(tc);
        }
        List<List<String>> rows = new ArrayList<>(response.rows());
        totalsRow = response.totals().isEmpty() ? null : response.totals();
        if (totalsRow != null) {
            rows.add(totalsRow);
        }
        table.getItems().setAll(rows);
        table.setPlaceholder(new EmptyState("No records", "Nothing matches the chosen filters."));
        if (rows.isEmpty()) {
            table.getItems().clear();
        }
    }

    /** Column width from its longest value, within limits. */
    static double width(ReportColumn column, ReportResponse response, int index) {
        int longest = column.header().length();
        for (List<String> row : response.rows()) {
            String value = row.get(index);
            if (value != null) {
                longest = Math.max(longest, value.length());
            }
        }
        return Math.max(70, Math.min(320, longest * 7.5 + 22));
    }

    private void export(String format) {
        Map<String, Object> p;
        try {
            p = parameters();
        } catch (IllegalArgumentException e) {
            notification.show(NotificationBar.Kind.WARNING, e.getMessage());
            return;
        }
        Report report = current;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save " + report.name());
        chooser.getExtensionFilters().add(format.equals("xlsx")
                ? new FileChooser.ExtensionFilter("Excel workbook", "*.xlsx")
                : new FileChooser.ExtensionFilter("PDF document", "*.pdf"));
        chooser.setInitialFileName(fileName(report, p, format));
        java.io.File file = chooser.showSaveDialog(window());
        if (file == null) {
            return;
        }
        Path target = file.toPath();
        notification.show(NotificationBar.Kind.INFO, "Preparing " + report.name().toLowerCase(Locale.ROOT) + "...");
        setBusy(true);
        FxAsync.run(() -> {
            byte[] bytes = reports.export(report.code(), p, format);
            try {
                Files.write(target, bytes);
            } catch (IOException e) {
                throw new IllegalStateException("Could not save the file: " + e.getMessage(), e);
            }
            return target;
        }, saved -> {
            setBusy(false);
            notification.show(NotificationBar.Kind.SUCCESS, "Saved " + saved.getFileName() + " in "
                    + saved.getParent() + ".");
        }, error -> {
            setBusy(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    static String fileName(Report report, Map<String, Object> p, String format) {
        StringBuilder name = new StringBuilder(report.code());
        if (p.containsKey("from")) {
            name.append('-').append(p.get("from")).append("-to-").append(p.get("to"));
        } else if (p.containsKey("month")) {
            name.append('-').append(String.valueOf(p.get("type")).toLowerCase(Locale.ROOT)).append('-').append(p.get("month"));
        } else if (p.containsKey("year")) {
            name.append('-').append(p.get("year"));
        } else if (p.containsKey("runId")) {
            name.append('-').append(String.valueOf(p.get("runId")), 0, 8);
        } else {
            name.append('-').append(LocalDate.now());
        }
        return name + "." + format;
    }

    private void setBusy(boolean busy) {
        preview.setDisable(busy);
        excel.setDisable(busy);
        pdf.setDisable(busy);
    }

    private void clearResult() {
        resultTitle.setText("");
        resultSubtitle.setText("");
        resultNotes.setText("");
        table.getColumns().clear();
        table.getItems().clear();
        totalsRow = null;
        table.setPlaceholder(new EmptyState("No preview yet", "Choose the filters and select Preview."));
    }

    private Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Reports";
    }

    @Override
    public String description() {
        return "Preview reports and export them to Excel or PDF";
    }

    @Override
    public Node root() {
        return root;
    }
}

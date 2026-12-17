package com.company.hris.desktop.views;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.dashboard.DashboardResponse;
import com.company.hris.contracts.dashboard.DashboardResponse.Activity;
import com.company.hris.contracts.dashboard.DashboardResponse.AttendanceDay;
import com.company.hris.contracts.dashboard.DashboardResponse.MonthCost;
import com.company.hris.contracts.dashboard.DashboardResponse.PayrollRef;
import com.company.hris.desktop.components.BarChartView;
import com.company.hris.desktop.components.EmptyState;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.services.ReportService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;

/**
 * Today's workforce and payroll status from the server. Each section appears only when the server sends
 * it, which follows the user's permissions. Every figure is computed from stored records.
 */
public class DashboardView implements View {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH);
    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.ENGLISH);

    private final ReportService service;
    private final CurrentUserResponse user;
    private final String serverDescription;
    private final VBox content = new VBox(16);
    private final ScrollPane root = new ScrollPane(content);
    private final NotificationBar notification = new NotificationBar();
    private final Label dateLabel = new Label();
    private final VBox sections = new VBox(16);

    public DashboardView(ReportService service, CurrentUserResponse user, String serverDescription) {
        this.service = service;
        this.user = user;
        this.serverDescription = serverDescription;
        content.getStyleClass().add("content-page");
        content.setPadding(new Insets(24));
        root.setFitToWidth(true);
        root.getStyleClass().add("form-scroll");

        Label greeting = new Label(user.displayName());
        greeting.getStyleClass().add("section-title");
        dateLabel.getStyleClass().add("text-muted");
        Button refresh = new Button("Refresh");
        refresh.getStyleClass().add("button-secondary");
        refresh.setOnAction(event -> load());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox top = new HBox(12, new VBox(2, greeting, dateLabel), spacer, refresh);
        top.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().addAll(notification, top, sections);
    }

    private void load() {
        FxAsync.run(service::dashboard, this::show,
                error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void show(DashboardResponse d) {
        notification.hide();
        dateLabel.setText(LONG_DAY.format(d.date()) + "   " + String.join(", ", user.roles().stream()
                .map(Format::label).toList()) + "   " + serverDescription);
        sections.getChildren().clear();

        List<Node> tiles = new ArrayList<>();
        if (d.headcount() != null) {
            tiles.add(tile("Active employees", String.valueOf(d.headcount().active()),
                    d.headcount().suspended() == 0 ? hiredText(d) : d.headcount().suspended() + " suspended. " + hiredText(d)));
        }
        if (d.attendance() != null) {
            var a = d.attendance();
            tiles.add(tile("Present today", String.valueOf(a.present()), "of " + a.scheduled() + " scheduled"
                    + (a.notYetIn() > 0 ? ", " + a.notYetIn() + " not yet in" : "")));
            tiles.add(tile("Absent", String.valueOf(a.absent()), "counted after the day ends"));
            tiles.add(tile("Late", String.valueOf(a.late()), "after the grace period"));
            tiles.add(tile("On leave", String.valueOf(a.onLeave()), "approved leave today"));
        }
        if (d.pending() != null) {
            List<String> parts = new ArrayList<>();
            if (d.pending().leaveRequests() != null) {
                parts.add(d.pending().leaveRequests() + " leave");
            }
            if (d.pending().payrollsToApprove() != null) {
                parts.add(d.pending().payrollsToApprove() + " payroll");
            }
            int total = (d.pending().leaveRequests() == null ? 0 : d.pending().leaveRequests())
                    + (d.pending().payrollsToApprove() == null ? 0 : d.pending().payrollsToApprove());
            tiles.add(tile("Waiting for approval", String.valueOf(total), String.join(", ", parts)));
        }
        if (!tiles.isEmpty()) {
            HBox row = new HBox(12);
            for (Node tile : tiles) {
                HBox.setHgrow(tile, Priority.ALWAYS);
                row.getChildren().add(tile);
            }
            sections.getChildren().add(row);
        }

        List<Node> middle = new ArrayList<>();
        if (d.attendanceTrend() != null) {
            BarChartView trend = new BarChartView("Present, last 14 days", "Present", false, 120);
            trend.setBars(d.attendanceTrend().stream().map(day -> new BarChartView.Bar(DAY.format(day.date()),
                    day.present(), String.valueOf(day.present()), trendTip(day))).toList());
            trend.setEmptyText("No time records in the last 14 days",
                    "Bars appear once punches are imported or entered.");
            trend.setCaption("Employees with a time record each day. Hover a day for absences, late and leave.");
            middle.add(trend);
        }
        if (d.payroll() != null) {
            middle.add(payroll(d.payroll()));
        }
        addRow(middle);

        List<Node> bottom = new ArrayList<>();
        if (d.headcount() != null && !d.headcount().byDepartment().isEmpty()) {
            BarChartView departments = new BarChartView("Employees by department", "Employees", true, 0);
            departments.setBars(d.headcount().byDepartment().stream().map(dep -> new BarChartView.Bar(dep.department(),
                    dep.employees(), String.valueOf(dep.employees()), dep.department() + ": " + dep.employees()
                    + " active or suspended")).toList());
            bottom.add(departments);
        }
        if (d.recentActivity() != null) {
            bottom.add(activity(d.recentActivity()));
        }
        addRow(bottom);

        if (sections.getChildren().isEmpty()) {
            EmptyState empty = new EmptyState("Nothing to show",
                    "Your roles do not include the employee, attendance, payroll or audit figures shown here. "
                            + "Use the menu on the left for the parts of the system you can use.");
            empty.getStyleClass().add("panel");
            sections.getChildren().add(empty);
        }
    }

    private static String hiredText(DashboardResponse d) {
        return d.headcount().hiredThisMonth() + " hired, " + d.headcount().separatedThisMonth() + " left this month";
    }

    private static String trendTip(AttendanceDay day) {
        return LONG_DAY.format(day.date()) + "\nScheduled " + day.scheduled() + "\nPresent " + day.present()
                + "\nAbsent " + day.absent() + "\nLate " + day.late() + "\nOn leave " + day.onLeave();
    }

    private void addRow(List<Node> panels) {
        if (panels.isEmpty()) {
            return;
        }
        HBox row = new HBox(16);
        for (Node panel : panels) {
            HBox.setHgrow(panel, Priority.ALWAYS);
            if (panel instanceof Region region) {
                region.setMaxWidth(Double.MAX_VALUE);
                region.setPrefWidth(400);
            }
            row.getChildren().add(panel);
        }
        sections.getChildren().add(row);
    }

    private static VBox tile(String title, String value, String detail) {
        Label t = new Label(title);
        t.getStyleClass().add("total-label");
        Label v = new Label(value);
        v.getStyleClass().add("tile-value");
        Label s = new Label(detail);
        s.getStyleClass().add("hint");
        s.setWrapText(true);
        VBox tile = new VBox(4, t, v, s);
        tile.getStyleClass().addAll("panel", "stat-tile");
        tile.setMinWidth(150);
        tile.setMaxWidth(Double.MAX_VALUE);
        return tile;
    }

    private static Node payroll(DashboardResponse.Payroll p) {
        GridPane facts = new GridPane();
        facts.setHgap(24);
        facts.setVgap(10);
        payrollRow(facts, 0, "Next payroll", p.next());
        payrollRow(facts, 1, "Last finalized", p.lastFinalized());

        BarChartView cost = new BarChartView("Payroll cost, last 6 months", "Total cost", false, 110);
        cost.setBars(p.lastSixMonths().stream().map(m -> {
            BigDecimal total = m.grossPay().add(m.employerContributions());
            return new BarChartView.Bar(m.month().substring(0, 3), total.doubleValue(), short_(total), costTip(m));
        }).toList());
        cost.setEmptyText("No finalized payroll in the last 6 months", "Bars appear once payrolls are finalized.");
        cost.setCaption("Gross pay plus employer contributions of finalized payrolls, by the month the period ends.");
        cost.getStyleClass().remove("panel");
        cost.setPadding(Insets.EMPTY);

        Label heading = new Label("Payroll");
        heading.getStyleClass().add("section-title");
        VBox box = new VBox(12, heading, facts, cost);
        box.getStyleClass().add("panel");
        return box;
    }

    private static void payrollRow(GridPane grid, int row, String label, PayrollRef ref) {
        Label key = new Label(label);
        key.getStyleClass().add("text-muted");
        key.setMinWidth(Region.USE_PREF_SIZE);
        Label value = new Label(ref == null ? "None" : Format.dateRange(ref.startDate(), ref.endDate()) + ", pay date "
                + Format.date(ref.payDate()) + "   " + Format.label(ref.status())
                + (ref.employees() > 0 ? "\n" + ref.employees() + (ref.employees() == 1 ? " employee" : " employees")
                + ", net pay " + Format.money(ref.netPay()) : ""));
        value.setWrapText(true);
        grid.add(key, 0, row);
        grid.add(value, 1, row);
        GridPane.setValignment(key, javafx.geometry.VPos.TOP);
    }

    private static String costTip(MonthCost m) {
        return m.month() + "\nGross pay " + Format.money(m.grossPay()) + "\nEmployer contributions "
                + Format.money(m.employerContributions()) + "\nNet pay " + Format.money(m.netPay());
    }

    /** 1,234,567 -> 1.23M, 45,600 -> 45.6K, for bar labels only; tooltips and the table show full amounts. */
    static String short_(BigDecimal amount) {
        double v = amount.doubleValue();
        if (v == 0) {
            return "0";
        }
        if (Math.abs(v) >= 1_000_000) {
            return String.format(Locale.ENGLISH, "%.2fM", v / 1_000_000);
        }
        if (Math.abs(v) >= 1_000) {
            return String.format(Locale.ENGLISH, "%.1fK", v / 1_000);
        }
        return String.format(Locale.ENGLISH, "%.0f", v);
    }

    private static Node activity(List<Activity> entries) {
        Label heading = new Label("Recent activity");
        heading.getStyleClass().add("section-title");
        VBox list = new VBox(8, heading);
        if (entries.isEmpty()) {
            list.getChildren().add(new Label("No activity recorded yet."));
        }
        for (Activity a : entries) {
            Label what = new Label(Format.label(a.action()) + (a.outcome().equals("SUCCESS") ? ""
                    : "  (" + Format.label(a.outcome()).toLowerCase(Locale.ROOT) + ")"));
            Label who = new Label((a.user() == null ? "system" : a.user()) + "   " + Format.dateTime(a.at()));
            who.getStyleClass().add("hint");
            list.getChildren().add(new VBox(1, what, who));
        }
        list.getStyleClass().add("panel");
        return list;
    }

    @Override
    public String title() {
        return "Dashboard";
    }

    @Override
    public String description() {
        return "Overview of today's workforce and payroll status";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        load();
    }
}

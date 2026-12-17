package com.company.hris.desktop.views.leave;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.IntStream;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.leave.LeaveBalanceResponse;
import com.company.hris.contracts.leave.LeaveLedgerEntryResponse;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/** One employee's leave balances for a year and the credit history behind them. */
public class LeaveBalancesView implements View {

    private static final ZoneId MANILA = ZoneId.of("Asia/Manila");

    private final LeaveService service;
    private final EmployeeService employees;
    private final boolean canManage;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final Label employeeLabel = new Label("No employee selected");
    private final ComboBox<Integer> year;
    private final List<Integer> years;
    private final TableView<LeaveBalanceResponse> balances = Tables.table("No balances",
            "Choose an employee. Leave types that use credits are listed here.");
    private final TableView<LeaveLedgerEntryResponse> history = Tables.table("No credit history",
            "Credits, adjustments and approved leave for the year appear here.");
    private final LoadingPane balancesLoading = new LoadingPane(balances);
    private final LoadingPane historyLoading = new LoadingPane(history);
    private final Button adjust = new Button("Adjust credits");
    private EmployeeSummaryResponse employee;

    public LeaveBalancesView(LeaveService service, EmployeeService employees, CurrentUserResponse user) {
        this.service = service;
        this.employees = employees;
        this.canManage = user.hasPermission(PermissionCodes.LEAVE_MANAGE);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        int currentYear = LocalDate.now(MANILA).getYear();
        years = IntStream.rangeClosed(currentYear - 3, currentYear + 1).boxed().toList();
        year = Forms.combo(years, String::valueOf);
        year.setValue(currentYear);
        year.valueProperty().addListener((obs, old, value) -> reload());

        balances.getColumns().add(Tables.column("Leave", 220, b -> b.leaveTypeCode() + "  " + b.leaveTypeName()));
        balances.getColumns().add(Tables.column("Credited", 90, b -> Format.days(b.credited())));
        balances.getColumns().add(Tables.column("Used", 80, b -> Format.days(b.used())));
        balances.getColumns().add(Tables.column("Pending", 80, b -> Format.days(b.pending())));
        balances.getColumns().add(Tables.column("Available", 90, b -> Format.days(b.available())));

        history.getColumns().add(Tables.column("Recorded", 160, e -> Format.dateTime(e.recordedAt())));
        history.getColumns().add(Tables.column("Leave", 70, LeaveLedgerEntryResponse::leaveTypeCode));
        history.getColumns().add(Tables.column("Entry", 100, e -> Format.label(e.entryType())));
        history.getColumns().add(Tables.column("Days", 70, e -> signed(e.days())));
        history.getColumns().add(Tables.column("Reason", 260, LeaveLedgerEntryResponse::reason));
        history.getColumns().add(Tables.column("By", 120, LeaveLedgerEntryResponse::recordedBy));

        Button choose = new Button("Choose employee");
        choose.getStyleClass().add("button-secondary");
        choose.setOnAction(event -> chooseEmployee());
        employeeLabel.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(10, employeeLabel, choose, new Label("Year"), year, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);
        if (canManage) {
            adjust.getStyleClass().add("button-secondary");
            adjust.setOnAction(event -> openCredits(false));
            Button yearly = new Button("Give yearly credits");
            yearly.getStyleClass().add("button-primary");
            yearly.setOnAction(event -> openCredits(true));
            bar.getChildren().addAll(adjust, yearly);
        }
        bar.getChildren().forEach(node -> {
            if (node instanceof Region region && node != spacer) {
                region.setMinWidth(Region.USE_PREF_SIZE);
            }
        });
        VBox header = new VBox(10, bar);
        header.getStyleClass().add("panel");

        VBox balancePanel = new VBox(10, Forms.section("Balances"), balancesLoading);
        balancePanel.getStyleClass().add("panel");
        balancesLoading.setPrefHeight(200);
        VBox historyPanel = new VBox(10, Forms.section("Credit history"), historyLoading);
        historyPanel.getStyleClass().add("panel");
        VBox.setVgrow(historyLoading, Priority.ALWAYS);
        VBox.setVgrow(historyPanel, Priority.ALWAYS);
        root.getChildren().addAll(notification, header, balancePanel, historyPanel);
        adjust.setDisable(true);
    }

    private static String signed(BigDecimal days) {
        return days.signum() > 0 ? "+" + Format.days(days) : Format.days(days);
    }

    private void chooseEmployee() {
        new EmployeePickerDialog(window(), employees, null, "Select employee", false).showAndWait()
                .ifPresent(selected -> {
                    employee = selected;
                    employeeLabel.setText(selected.fullName() + "   " + selected.employeeNumber());
                    adjust.setDisable(false);
                    reload();
                });
    }

    private void reload() {
        if (employee == null || year.getValue() == null) {
            return;
        }
        var id = employee.id();
        int selectedYear = year.getValue();
        balancesLoading.setLoading(true);
        FxAsync.run(() -> service.balances(id, selectedYear), list -> {
            balancesLoading.setLoading(false);
            balances.getItems().setAll(list);
        }, error -> {
            balancesLoading.setLoading(false);
            balances.getItems().clear();
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
        historyLoading.setLoading(true);
        FxAsync.run(() -> service.ledger(id, selectedYear), list -> {
            historyLoading.setLoading(false);
            history.getItems().setAll(list);
        }, error -> {
            historyLoading.setLoading(false);
            history.getItems().clear();
        });
    }

    private void openCredits(boolean yearly) {
        if (!yearly && employee == null) {
            return;
        }
        FxAsync.run(service::types, all -> {
            List<LeaveTypeResponse> creditTypes = all.stream()
                    .filter(t -> t.tracksBalance() && (t.active() || !yearly)).toList();
            if (creditTypes.isEmpty()) {
                notification.show(NotificationBar.Kind.WARNING, "No leave type uses credits. Create one under "
                        + "Leave Types and tick \"Uses credits\".");
                return;
            }
            int selectedYear = year.getValue() == null ? LocalDate.now(MANILA).getYear() : year.getValue();
            new CreditDialog(window(), service, yearly ? null : employee.id(),
                    yearly ? null : employee.fullName() + "   " + employee.employeeNumber(),
                    creditTypes, years, selectedYear).showAndWait().ifPresent(summary -> {
                        notification.show(NotificationBar.Kind.SUCCESS, summary);
                        reload();
                    });
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Leave Balances";
    }

    @Override
    public String description() {
        return "Leave credits per employee and year, with their full history";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        reload();
    }
}

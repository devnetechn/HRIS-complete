package com.company.hris.desktop.views.payroll;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** All payroll runs; opening one shows its register and workflow. */
public class PayrollRunsView implements View {

    private final PayrollService service;
    private final EmployeeService employees;
    private final CurrentUserResponse user;
    private final Consumer<View> navigator;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final ComboBox<PayrollStatus> status;
    private final ComboBox<Integer> year;
    private final TableView<PayrollRunResponse> table = Tables.table("No payroll yet",
            "Create a payroll for a pay period. It is computed from the employees' time records.");
    private final LoadingPane loading = new LoadingPane(table);
    private final Label count = new Label();
    private final Button open = new Button("Open");

    public PayrollRunsView(PayrollService service, EmployeeService employees, CurrentUserResponse user,
                           Consumer<View> navigator) {
        this.service = service;
        this.employees = employees;
        this.user = user;
        this.navigator = navigator;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        List<PayrollStatus> statuses = new ArrayList<>();
        statuses.add(null);
        statuses.addAll(List.of(PayrollStatus.values()));
        status = Forms.nullableCombo(statuses, s -> s == null ? "All statuses" : Format.label(s));
        status.setPrefWidth(150);
        int currentYear = LocalDate.now(ZoneId.of("Asia/Manila")).getYear();
        List<Integer> years = new ArrayList<>();
        years.add(null);
        years.addAll(IntStream.rangeClosed(currentYear - 5, currentYear + 1).boxed().toList().reversed());
        year = Forms.nullableCombo(years, y -> y == null ? "All years" : String.valueOf(y));
        year.setPrefWidth(120);
        year.setValue(currentYear);
        status.valueProperty().addListener((obs, old, value) -> load());
        year.valueProperty().addListener((obs, old, value) -> load());

        buildTable();
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox toolbar = new HBox(8, new Label("Show"), status, year, count, spacer, open);
        toolbar.getStyleClass().add("toolbar");
        count.getStyleClass().add("hint");
        open.getStyleClass().add("button-secondary");
        open.setOnAction(event -> openSelected());
        if (user.hasPermission(PermissionCodes.PAYROLL_PREPARE)) {
            Button create = new Button("New payroll");
            create.getStyleClass().add("button-primary");
            create.setOnAction(event -> create());
            toolbar.getChildren().add(create);
        }
        toolbar.getChildren().forEach(node -> {
            if (node instanceof Region region && node != spacer) {
                region.setMinWidth(Region.USE_PREF_SIZE);
            }
        });

        VBox panel = new VBox(10, toolbar, loading);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(loading, Priority.ALWAYS);
        VBox.setVgrow(panel, Priority.ALWAYS);
        root.getChildren().addAll(notification, panel);
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, r) -> open.setDisable(r == null));
        open.setDisable(true);
        Tables.onOpen(table, run -> openRun(run));
    }

    private void buildTable() {
        table.getColumns().add(Tables.column("Pay period", 200, PayrollText::period));
        table.getColumns().add(Tables.column("Frequency", 110, r -> PayrollText.frequency(r.frequency())));
        table.getColumns().add(Tables.column("Pay date", 110, r -> Format.date(r.payDate())));
        table.getColumns().add(Tables.column("Status", 95, r -> Format.label(r.status())));
        table.getColumns().add(Tables.column("Employees", 85, r -> r.computedAt() == null ? "Not computed"
                : String.valueOf(r.employeeCount())));
        table.getColumns().add(PayrollText.amount("Gross pay", 120, PayrollRunResponse::totalGross));
        table.getColumns().add(PayrollText.amount("Deductions", 120, PayrollRunResponse::totalDeductions));
        table.getColumns().add(PayrollText.amount("Net pay", 120, PayrollRunResponse::totalNet));
        table.getColumns().add(Tables.column("Notes", 200, PayrollRunsView::notes));
        table.setRowFactory(view -> new TableRow<>() {
            @Override
            protected void updateItem(PayrollRunResponse item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("row-muted", "row-warning");
                if (!empty && item != null) {
                    if (item.status() == PayrollStatus.CANCELLED) {
                        getStyleClass().add("row-muted");
                    } else if (item.status() == PayrollStatus.SUBMITTED) {
                        getStyleClass().add("row-warning");
                    }
                }
            }
        });
    }

    private static String notes(PayrollRunResponse r) {
        if (r.status() == PayrollStatus.CANCELLED) {
            return "Cancelled: " + Format.orDash(r.cancelReason());
        }
        List<String> notes = new ArrayList<>();
        if (r.employeesWithWarnings() > 0) {
            notes.add(r.employeesWithWarnings() + (r.employeesWithWarnings() == 1 ? " employee" : " employees")
                    + " to check");
        }
        if (!r.warnings().isEmpty()) {
            notes.add(r.warnings().size() + " left out");
        }
        if (r.status() == PayrollStatus.SUBMITTED) {
            notes.add("Waiting for approval");
        }
        return String.join("; ", notes);
    }

    private void load() {
        PayrollStatus selectedStatus = status.getValue();
        Integer selectedYear = year.getValue();
        loading.setLoading(true);
        FxAsync.run(() -> service.runs(selectedStatus, selectedYear), list -> {
            loading.setLoading(false);
            table.getItems().setAll(list);
            count.setText(list.size() == 1 ? "1 payroll" : list.size() + " payrolls");
        }, error -> {
            loading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void create() {
        new CreatePayrollDialog(window(), service).showAndWait().ifPresent(this::openRun);
    }

    private void openSelected() {
        PayrollRunResponse selected = table.getSelectionModel().getSelectedItem();
        if (selected != null) {
            openRun(selected);
        }
    }

    private void openRun(PayrollRunResponse run) {
        navigator.accept(new PayrollRunView(run.id(), service, employees, user, () -> navigator.accept(this)));
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Payroll Runs";
    }

    @Override
    public String description() {
        return "Compute, approve and finalize payroll by pay period";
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

package com.company.hris.desktop.views.leave;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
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
import com.company.hris.contracts.leave.LeaveRequestResponse;
import com.company.hris.contracts.leave.LeaveStatus;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.services.LeaveService.Action;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/** Leave filed for all employees: filing, approval, rejection and cancellation. */
public class LeaveRequestsView implements View {

    private static final ZoneId MANILA = ZoneId.of("Asia/Manila");

    private final LeaveService service;
    private final EmployeeService employees;
    private final boolean canFile;
    private final boolean canApprove;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final ComboBox<LeaveStatus> status;
    private final ComboBox<Integer> year;
    private final TableView<LeaveRequestResponse> table = Tables.table("No leave found",
            "Leave filed for employees appears here. Change the status or year to see more.");
    private final LoadingPane loading = new LoadingPane(table);
    private final Button approve = new Button("Approve");
    private final Button reject = new Button("Reject");
    private final Button cancel = new Button("Cancel leave");
    private final Label count = new Label();

    public LeaveRequestsView(LeaveService service, EmployeeService employees, CurrentUserResponse user) {
        this.service = service;
        this.employees = employees;
        this.canFile = user.hasPermission(PermissionCodes.LEAVE_FILE)
                && user.hasPermission(PermissionCodes.EMPLOYEE_READ);
        this.canApprove = user.hasPermission(PermissionCodes.LEAVE_APPROVE);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        List<LeaveStatus> statuses = new ArrayList<>();
        statuses.add(null);
        statuses.addAll(List.of(LeaveStatus.values()));
        status = Forms.nullableCombo(statuses, s -> s == null ? "All statuses" : Format.label(s));
        status.setValue(LeaveStatus.PENDING);
        int currentYear = LocalDate.now(MANILA).getYear();
        List<Integer> years = new ArrayList<>();
        years.add(null);
        years.addAll(IntStream.rangeClosed(currentYear - 3, currentYear + 1).boxed().toList());
        year = Forms.nullableCombo(years, y -> y == null ? "All years" : String.valueOf(y));
        status.setPrefWidth(150);
        year.setPrefWidth(120);
        year.setValue(null);
        status.valueProperty().addListener((obs, old, value) -> load(null));
        year.valueProperty().addListener((obs, old, value) -> load(null));

        buildTable();

        Label showing = new Label("Show");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox toolbar = new HBox(8, showing, status, year, count, spacer);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        toolbar.getStyleClass().add("toolbar");
        if (canFile) {
            Button file = new Button("File leave");
            file.getStyleClass().add("button-primary");
            file.setOnAction(event -> fileLeave());
            toolbar.getChildren().add(file);
        }
        if (canApprove) {
            approve.getStyleClass().add("button-secondary");
            approve.setOnAction(event -> act(Action.APPROVE));
            reject.getStyleClass().add("button-secondary");
            reject.setOnAction(event -> act(Action.REJECT));
            toolbar.getChildren().addAll(approve, reject);
        }
        if (canFile || canApprove) {
            cancel.getStyleClass().add("button-secondary");
            cancel.setOnAction(event -> act(Action.CANCEL));
            toolbar.getChildren().add(cancel);
        }
        toolbar.getChildren().forEach(node -> {
            if (node instanceof Region region && node != spacer) {
                region.setMinWidth(Region.USE_PREF_SIZE);
            }
        });
        count.getStyleClass().add("hint");

        VBox panel = new VBox(10, toolbar, loading);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(loading, Priority.ALWAYS);
        VBox.setVgrow(panel, Priority.ALWAYS);
        root.getChildren().addAll(notification, panel);
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, r) -> updateButtons());
        updateButtons();
    }

    private void buildTable() {
        table.getColumns().add(Tables.column("Employee", 190, r -> r.employeeName() + "\n" + r.employeeNumber()));
        table.getColumns().add(Tables.column("Leave", 70, LeaveRequestResponse::leaveTypeCode));
        table.getColumns().add(Tables.column("Dates", 200, r -> Format.dateRange(r.startDate(), r.endDate())));
        table.getColumns().add(Tables.column("Days", 85, r -> Format.days(r.days()) + (r.halfDay() ? " (half)" : "")));
        table.getColumns().add(Tables.column("Status", 90, r -> Format.label(r.status())));
        table.getColumns().add(Tables.column("Reason", 170, LeaveRequestResponse::reason));
        table.getColumns().add(Tables.column("Filed", 165,
                r -> Format.orDash(r.filedBy()) + "\n" + Format.dateTime(r.filedAt())));
        table.getColumns().add(Tables.column("Decision", 200, LeaveRequestsView::decision));
        table.setRowFactory(view -> new TableRow<>() {
            @Override
            protected void updateItem(LeaveRequestResponse item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("row-muted", "row-warning");
                if (!empty && item != null) {
                    if (item.status() == LeaveStatus.REJECTED || item.status() == LeaveStatus.CANCELLED) {
                        getStyleClass().add("row-muted");
                    } else if (item.status() == LeaveStatus.PENDING) {
                        getStyleClass().add("row-warning");
                    }
                }
            }
        });
    }

    private static String decision(LeaveRequestResponse r) {
        StringBuilder text = new StringBuilder();
        if (r.decidedAt() != null) {
            text.append(r.status() == LeaveStatus.REJECTED ? "Rejected" : "Approved").append(" by ")
                    .append(Format.orDash(r.decidedBy()));
            if (r.decisionNote() != null) {
                text.append(": ").append(r.decisionNote());
            }
        }
        if (r.cancelledAt() != null) {
            if (!text.isEmpty()) {
                text.append("\n");
            }
            text.append("Cancelled by ").append(Format.orDash(r.cancelledBy())).append(": ").append(r.cancelReason());
        }
        return text.toString();
    }

    private void updateButtons() {
        LeaveRequestResponse selected = table.getSelectionModel().getSelectedItem();
        boolean pending = selected != null && selected.status() == LeaveStatus.PENDING;
        approve.setDisable(!pending);
        reject.setDisable(!pending);
        boolean cancellable = selected != null && (pending
                || selected.status() == LeaveStatus.APPROVED && canApprove);
        cancel.setDisable(!cancellable);
    }

    private void load(UUID reselect) {
        LeaveStatus selectedStatus = status.getValue();
        Integer selectedYear = year.getValue();
        loading.setLoading(true);
        FxAsync.run(() -> service.requests(selectedStatus, null, selectedYear), list -> {
            loading.setLoading(false);
            table.getItems().setAll(list);
            count.setText(list.size() == 1 ? "1 leave" : list.size() + " leaves");
            list.stream().filter(r -> r.id().equals(reselect)).findFirst()
                    .ifPresent(r -> table.getSelectionModel().select(r));
            updateButtons();
        }, error -> {
            loading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void fileLeave() {
        new EmployeePickerDialog(window(), employees, null, "File leave for", true).showAndWait()
                .ifPresent(employee -> FxAsync.run(service::types, all -> {
                    List<LeaveTypeResponse> active = all.stream().filter(LeaveTypeResponse::active).toList();
                    if (active.isEmpty()) {
                        notification.show(NotificationBar.Kind.WARNING,
                                "There are no active leave types. Create them under Leave Types first.");
                        return;
                    }
                    new FileLeaveDialog(window(), service, employee, active).showAndWait().ifPresent(filed -> {
                        notification.show(NotificationBar.Kind.SUCCESS, filed.leaveTypeCode() + " filed for "
                                + filed.employeeName() + ": " + Format.days(filed.days()) + " day(s), waiting for "
                                + "approval.");
                        if (status.getValue() != null && status.getValue() != LeaveStatus.PENDING) {
                            status.setValue(LeaveStatus.PENDING);
                        }
                        load(filed.id());
                    });
                }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error))));
    }

    private void act(Action action) {
        LeaveRequestResponse selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        new LeaveActionDialog(window(), service, selected, action).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Leave of " + saved.employeeName() + " "
                    + Format.label(saved.status()).toLowerCase() + ".");
            load(saved.id());
        });
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Leave Requests";
    }

    @Override
    public String description() {
        return "File, approve and cancel employee leave";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        LeaveRequestResponse selected = table.getSelectionModel().getSelectedItem();
        load(selected == null ? null : selected.id());
    }
}

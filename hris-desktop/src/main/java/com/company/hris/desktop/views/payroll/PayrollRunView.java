package com.company.hris.desktop.views.payroll;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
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
import javafx.stage.FileChooser;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.payroll.PayrollApprovalEntry;
import com.company.hris.contracts.payroll.PayrollDetailResponse;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.contracts.payroll.RunItemResponse;
import com.company.hris.desktop.components.Dialogs;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.StatusBadge;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.services.PayrollService.Action;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/** One payroll run: its register, one-time items, history, workflow actions and payslips. */
class PayrollRunView implements View {

    private final UUID runId;
    private final PayrollService service;
    private final EmployeeService employees;
    private final boolean canPrepare;
    private final boolean canApprove;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final Label heading = new Label();
    private final Label meta = new Label();
    private final StatusBadge badge = new StatusBadge();
    private final FlowPane figures = new FlowPane(28, 8);
    private final HBox actions = new HBox(8);
    private final TableView<PayrollDetailResponse> register = Tables.table("Not computed yet",
            "Compute the payroll to see each employee's pay.");
    private final LoadingPane registerLoading = new LoadingPane(register);
    private final TableView<RunItemResponse> items = Tables.table("No one-time items",
            "Bonuses and corrections of earlier payrolls added to this payroll appear here.");
    private final TableView<PayrollApprovalEntry> history = Tables.table("No history", "");
    private final Button removeItem = new Button("Remove item");
    private PayrollRunResponse run;

    PayrollRunView(UUID runId, PayrollService service, EmployeeService employees, CurrentUserResponse user,
                   Runnable onBack) {
        this.runId = runId;
        this.service = service;
        this.employees = employees;
        this.canPrepare = user.hasPermission(PermissionCodes.PAYROLL_PREPARE);
        this.canApprove = user.hasPermission(PermissionCodes.PAYROLL_APPROVE);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        Button back = new Button("Back to payroll runs");
        back.getStyleClass().add("button-link");
        back.setOnAction(event -> onBack.run());
        heading.getStyleClass().add("profile-name");
        meta.getStyleClass().add("profile-meta");
        HBox titleRow = new HBox(12, heading, badge);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        VBox header = new VBox(4, back, titleRow, meta);
        header.getStyleClass().add("profile-header");
        figures.getStyleClass().add("totals-bar");
        actions.getStyleClass().add("toolbar");

        buildRegister();
        buildItems();
        buildHistory();
        TabPane tabs = new TabPane(
                new Tab("Payroll register", tab(registerLoading, registerHint())),
                new Tab("One-time items", tab(items, itemActions())),
                new Tab("History", tab(history, null)));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);

        VBox panel = new VBox(12, header, figures, actions, tabs);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(panel, Priority.ALWAYS);
        root.getChildren().addAll(notification, panel);
    }

    private static VBox tab(Node table, Node footer) {
        VBox box = new VBox(10, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        if (footer != null) {
            box.getChildren().add(footer);
        }
        box.getStyleClass().add("tab-content");
        return box;
    }

    private Node registerHint() {
        Label hint = new Label("Double-click an employee to see the pay lines and notes. Submitting computes the "
                + "payroll again, so the approver sees current figures.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        return hint;
    }

    private Node itemActions() {
        Button add = new Button("Add item");
        add.getStyleClass().add("button-secondary");
        add.setOnAction(event -> addItem());
        removeItem.getStyleClass().add("button-secondary");
        removeItem.setOnAction(event -> removeItem());
        items.getSelectionModel().selectedItemProperty().addListener((obs, old, i) -> updateItemButtons());
        HBox box = new HBox(8, add, removeItem);
        box.getStyleClass().add("toolbar");
        box.visibleProperty().set(canPrepare);
        box.setManaged(canPrepare);
        return box;
    }

    private void buildRegister() {
        register.getColumns().add(Tables.column("Employee", 200, d -> d.employeeName() + "\n" + d.employeeNumber()));
        register.getColumns().add(Tables.column("Rate", 120, d -> Format.money(d.rateAmount()) + "\n"
                + Format.label(d.rateType()).toLowerCase()));
        register.getColumns().add(Tables.column("Worked", 95, d -> Format.days(d.daysWorked())
                + (d.daysAbsent().signum() > 0 ? "\n" + Format.days(d.daysAbsent()) + " absent" : "")));
        register.getColumns().add(PayrollText.amount("Gross pay", 110, PayrollDetailResponse::grossPay));
        register.getColumns().add(PayrollText.amount("Contributions", 110,
                PayrollDetailResponse::employeeContributions));
        register.getColumns().add(PayrollText.amount("Tax", 95, PayrollDetailResponse::withholdingTax));
        register.getColumns().add(PayrollText.amount("Other deductions", 120, PayrollDetailResponse::otherDeductions));
        register.getColumns().add(PayrollText.amount("Net pay", 115, PayrollDetailResponse::netPay));
        register.getColumns().add(Tables.column("Notes", 220, d -> d.warnings().isEmpty() ? ""
                : d.warnings().getFirst() + (d.warnings().size() > 1 ? "\n+" + (d.warnings().size() - 1) + " more" : "")));
        register.setRowFactory(view -> new TableRow<>() {
            @Override
            protected void updateItem(PayrollDetailResponse item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("row-warning", "row-danger");
                if (!empty && item != null) {
                    if (item.netPay().signum() < 0) {
                        getStyleClass().add("row-danger");
                    } else if (!item.warnings().isEmpty()) {
                        getStyleClass().add("row-warning");
                    }
                }
            }
        });
        Tables.onOpen(register, this::showDetail);
    }

    private void buildItems() {
        items.getColumns().add(Tables.column("Employee", 200, i -> employeeName(i.employeeId())));
        items.getColumns().add(Tables.column("Kind", 90, i -> Format.label(i.kind())));
        items.getColumns().add(Tables.column("Item", 180, RunItemResponse::label));
        items.getColumns().add(PayrollText.amount("Amount", 110, RunItemResponse::amount));
        items.getColumns().add(Tables.column("Taxable", 70, i -> i.taxable() ? "Yes" : "No"));
        items.getColumns().add(Tables.column("Reason", 220, RunItemResponse::reason));
        items.getColumns().add(Tables.column("Added", 160, i -> Format.orDash(i.createdBy()) + "\n"
                + Format.dateTime(i.createdAt())));
    }

    private void buildHistory() {
        history.getColumns().add(Tables.column("When", 170, a -> Format.dateTime(a.actedAt())));
        history.getColumns().add(Tables.column("Step", 110, a -> Format.label(a.action())));
        history.getColumns().add(Tables.column("By", 140, a -> Format.orDash(a.actor())));
        history.getColumns().add(Tables.column("Note", 360, a -> a.note() == null ? "" : a.note()));
    }

    private String employeeName(UUID employeeId) {
        return register.getItems().stream().filter(d -> d.employeeId().equals(employeeId)).findFirst()
                .map(d -> d.employeeName() + "\n" + d.employeeNumber()).orElse(employeeId.toString());
    }

    // ------------------------------------------------------------------ loading

    private void load() {
        registerLoading.setLoading(true);
        FxAsync.run(() -> new Loaded(service.run(runId), service.register(runId), service.items(runId),
                service.approvals(runId)), loaded -> {
            registerLoading.setLoading(false);
            show(loaded);
        }, error -> {
            registerLoading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private record Loaded(PayrollRunResponse run, List<PayrollDetailResponse> details, List<RunItemResponse> items,
                          List<PayrollApprovalEntry> history) {
    }

    private void show(Loaded loaded) {
        run = loaded.run();
        heading.setText("Payroll " + PayrollText.period(run));
        badge.setPayrollStatus(run.status());
        meta.setText(PayrollText.frequency(run.frequency()) + "   Pay date " + Format.date(run.payDate()) + "   "
                + PayrollText.portion(run.contributionPortion())
                + (run.computedAt() == null ? "" : "   Computed " + Format.dateTime(run.computedAt()) + " by "
                + Format.orDash(run.computedBy())));
        figures.getChildren().setAll(
                PayrollText.figure("Employees", String.valueOf(run.employeeCount())),
                PayrollText.figure("Gross pay", Format.money(run.totalGross())),
                PayrollText.figure("Deductions", Format.money(run.totalDeductions())),
                PayrollText.figure("Net pay", Format.money(run.totalNet())),
                PayrollText.figure("Employer contributions", Format.money(run.totalEmployer())));
        ((Label) ((VBox) figures.getChildren().get(3)).getChildren().get(1)).getStyleClass().add("net-value");
        register.getItems().setAll(loaded.details());
        items.getItems().setAll(loaded.items());
        history.getItems().setAll(loaded.history().reversed());
        buildActions();
        updateItemButtons();
        statusNotice();
    }

    private void statusNotice() {
        List<String> notes = new ArrayList<>();
        if (!run.warnings().isEmpty()) {
            notes.add("Left out of this payroll: " + String.join(" ", run.warnings()));
        }
        long negative = register.getItems().stream().filter(d -> d.netPay().signum() < 0).count();
        if (negative > 0) {
            notes.add(negative + " employee(s) have negative net pay; the payroll cannot be submitted.");
        }
        switch (run.status()) {
            case FINALIZED -> notification.show(NotificationBar.Kind.SUCCESS, "Finalized "
                    + Format.dateTime(run.finalizedAt()) + " by " + Format.orDash(run.finalizedBy())
                    + ". This payroll can no longer change; correct it with items in a later payroll.");
            case CANCELLED -> notification.show(NotificationBar.Kind.INFO, "Cancelled by "
                    + Format.orDash(run.cancelledBy()) + ": " + run.cancelReason());
            default -> {
                if (notes.isEmpty()) {
                    notification.hide();
                } else {
                    notification.show(NotificationBar.Kind.WARNING, String.join(" ", notes));
                }
            }
        }
    }

    private void buildActions() {
        actions.getChildren().clear();
        PayrollStatus status = run.status();
        if (canPrepare && status == PayrollStatus.DRAFT) {
            actions.getChildren().add(action(run.computedAt() == null ? "Compute" : "Compute again", Action.COMPUTE,
                    true));
            actions.getChildren().add(action("Submit for approval", Action.SUBMIT, false));
        }
        if (canApprove && status == PayrollStatus.SUBMITTED) {
            actions.getChildren().add(action("Approve", Action.APPROVE, true));
        }
        if (canApprove && status == PayrollStatus.APPROVED) {
            actions.getChildren().add(action("Finalize", Action.FINALIZE, true));
        }
        if ((status == PayrollStatus.SUBMITTED && (canPrepare || canApprove))
                || (status == PayrollStatus.APPROVED && canApprove)) {
            actions.getChildren().add(action("Return to draft", Action.RETURN, false));
        }
        if (canPrepare && status == PayrollStatus.DRAFT) {
            actions.getChildren().add(action("Cancel payroll", Action.CANCEL, false));
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        actions.getChildren().add(spacer);
        if (status != PayrollStatus.CANCELLED && run.computedAt() != null) {
            Button one = new Button("Payslip of selected");
            one.getStyleClass().add("button-secondary");
            one.setOnAction(event -> savePayslips(true));
            one.disableProperty().bind(register.getSelectionModel().selectedItemProperty().isNull());
            Button all = new Button("All payslips (PDF)");
            all.getStyleClass().add("button-secondary");
            all.setOnAction(event -> savePayslips(false));
            actions.getChildren().addAll(one, all);
        }
        actions.getChildren().forEach(node -> {
            if (node instanceof Region region && node != spacer) {
                region.setMinWidth(Region.USE_PREF_SIZE);
            }
        });
    }

    private Button action(String text, Action action, boolean primary) {
        Button button = new Button(text);
        button.getStyleClass().add(primary ? "button-primary" : "button-secondary");
        button.setOnAction(event -> act(action));
        return button;
    }

    // ------------------------------------------------------------------ actions

    private void act(Action action) {
        if (action == Action.COMPUTE) {
            notification.show(NotificationBar.Kind.INFO, "Computing the payroll from the time records...");
            actions.setDisable(true);
            FxAsync.run(() -> service.act(runId, Action.COMPUTE,
                    new com.company.hris.contracts.payroll.PayrollActionRequest(null, run.version())), computed -> {
                actions.setDisable(false);
                load();
            }, error -> {
                actions.setDisable(false);
                notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
            });
            return;
        }
        new PayrollActionDialog(window(), service, run, action).showAndWait().ifPresent(saved -> load());
    }

    private void addItem() {
        new EmployeePickerDialog(window(), employees, null, "Add an item for", false).showAndWait()
                .ifPresent(employee -> new RunItemDialog(window(), service, run, employee).showAndWait()
                        .ifPresent(item -> {
                            notification.show(NotificationBar.Kind.SUCCESS, item.label() + " added; "
                                    + employee.fullName() + "'s pay was computed again.");
                            load();
                        }));
    }

    private void removeItem() {
        RunItemResponse selected = items.getSelectionModel().getSelectedItem();
        if (selected == null || !Dialogs.confirm(window(), "Remove item", "Remove " + selected.label() + " ("
                + Format.money(selected.amount()) + ") from this payroll?", "Remove")) {
            return;
        }
        FxAsync.run(() -> {
            service.removeItem(runId, selected.id());
            return true;
        }, done -> load(), error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void updateItemButtons() {
        removeItem.setDisable(run == null || run.status() != PayrollStatus.DRAFT
                || items.getSelectionModel().getSelectedItem() == null);
    }

    private void showDetail(PayrollDetailResponse row) {
        FxAsync.run(() -> service.detail(runId, row.id()),
                detail -> new PayDetailDialog(window(), detail).showAndWait(),
                error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void savePayslips(boolean selectedOnly) {
        PayrollDetailResponse selected = register.getSelectionModel().getSelectedItem();
        if (selectedOnly && selected == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save payslips");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF files", "*.pdf"));
        String period = run.startDate() + "_" + run.endDate();
        chooser.setInitialFileName(selectedOnly ? "payslip-" + selected.employeeNumber() + "-" + period + ".pdf"
                : "payslips-" + period + ".pdf");
        java.io.File file = chooser.showSaveDialog(window());
        if (file == null) {
            return;
        }
        Path target = file.toPath();
        UUID employeeId = selectedOnly ? selected.employeeId() : null;
        notification.show(NotificationBar.Kind.INFO, "Preparing the payslips...");
        FxAsync.run(() -> {
            byte[] pdf = service.payslips(runId, employeeId);
            try {
                Files.write(target, pdf);
            } catch (IOException e) {
                throw new IllegalStateException("Could not save " + target.getFileName() + ": " + e.getMessage(), e);
            }
            return target;
        }, saved -> notification.show(NotificationBar.Kind.SUCCESS, "Saved " + saved
                + (run.status() == PayrollStatus.FINALIZED ? "." : ". The payslips are marked not final until the "
                + "payroll is finalized.")),
                error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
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
        return "Payroll register, approval and payslips";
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

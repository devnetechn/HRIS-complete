package com.company.hris.desktop.views.employee;

import java.io.File;
import java.nio.file.Files;
import java.util.UUID;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.employee.CompensationRateResponse;
import com.company.hris.contracts.employee.EmergencyContactResponse;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmployeeDocumentResponse;
import com.company.hris.contracts.employee.EmploymentHistoryResponse;
import com.company.hris.contracts.employee.EmploymentInfoResponse;
import com.company.hris.contracts.employee.GovernmentIdsResponse;
import com.company.hris.desktop.components.Dialogs;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.StatusBadge;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** One employee's record. Tabs and actions follow the signed-in user's permissions. */
public class EmployeeProfileView implements View {

    private final UUID employeeId;
    private final EmployeeService service;
    private final OrganizationService organization;
    private final boolean canManage;
    private final boolean canSeeIds;
    private final boolean canReadPay;
    private final boolean canManagePay;
    private final boolean canReadDocs;
    private final boolean canManageDocs;

    private final VBox root = new VBox(14);
    private final NotificationBar notification = new NotificationBar();
    private final Label name = new Label();
    private final Label meta = new Label();
    private final StatusBadge badge = new StatusBadge();
    private final TabPane tabs = new TabPane();
    private final LoadingPane loading;

    private final GridPane personalGrid = Forms.grid();
    private final GridPane employmentGrid = Forms.grid();
    private final GridPane idsGrid = Forms.grid();
    private final Button revealIds = new Button("Show full numbers");
    private final TableView<EmploymentHistoryResponse> history =
            Tables.table("No history", "Employment changes appear here.");
    private final TableView<EmergencyContactResponse> contacts =
            Tables.table("No emergency contacts", "Add at least one person to contact in an emergency.");
    private final TableView<CompensationRateResponse> rates =
            Tables.table("No pay rates", "Add the employee's pay rate before the first payroll.");
    private final TableView<EmployeeDocumentResponse> documents =
            Tables.table("No documents", "Uploaded contracts, IDs and clearances appear here.");

    private EmployeeDetailResponse employee;
    private boolean idsRevealed;

    public EmployeeProfileView(UUID employeeId, EmployeeService service, OrganizationService organization,
                               CurrentUserResponse user, Runnable onBack) {
        this.employeeId = employeeId;
        this.service = service;
        this.organization = organization;
        canManage = user.hasPermission(PermissionCodes.EMPLOYEE_MANAGE);
        canSeeIds = user.hasPermission(PermissionCodes.EMPLOYEE_SENSITIVE_READ);
        canReadPay = user.hasPermission(PermissionCodes.COMPENSATION_READ);
        canManagePay = user.hasPermission(PermissionCodes.COMPENSATION_MANAGE);
        canReadDocs = user.hasPermission(PermissionCodes.EMPLOYEE_DOCUMENT_READ);
        canManageDocs = user.hasPermission(PermissionCodes.EMPLOYEE_DOCUMENT_MANAGE);

        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        Button back = new Button("Back to employees");
        back.getStyleClass().add("button-link");
        back.setOnAction(event -> onBack.run());
        name.getStyleClass().add("profile-name");
        meta.getStyleClass().add("profile-meta");
        HBox titleRow = new HBox(12, name, badge);
        titleRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox header = new VBox(4, back, titleRow, meta);
        header.getStyleClass().add("profile-header");

        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().add(tab("Personal", personalTab()));
        tabs.getTabs().add(tab("Employment", employmentTab()));
        tabs.getTabs().add(tab("Government IDs", idsTab()));
        tabs.getTabs().add(tab("Emergency contacts", contactsTab()));
        if (canReadPay) {
            tabs.getTabs().add(tab("Compensation", compensationTab()));
        }
        if (canReadDocs) {
            tabs.getTabs().add(tab("Documents", documentsTab()));
        }
        VBox panel = new VBox(tabs);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(tabs, Priority.ALWAYS);
        loading = new LoadingPane(panel);
        VBox.setVgrow(loading, Priority.ALWAYS);
        root.getChildren().addAll(header, notification, loading);
    }

    // ----- tabs -----

    private Node personalTab() {
        return content(toolbar(canManage ? action("Edit", this::editPersonal) : null), personalGrid);
    }

    private Node employmentTab() {
        history.getColumns().add(Tables.column("Effective", 110, h -> Format.date(h.effectiveDate())));
        history.getColumns().add(Tables.column("Change", 140, h -> Format.label(h.changeType())));
        history.getColumns().add(Tables.column("Position", 170, h -> h.positionTitle() + ", " + h.departmentName()));
        history.getColumns().add(Tables.column("Type", 100, h -> Format.label(h.employmentType())));
        history.getColumns().add(Tables.column("Status", 90, h -> Format.label(h.employmentStatus())));
        history.getColumns().add(Tables.column("Supervisor", 140, EmploymentHistoryResponse::supervisorName));
        history.getColumns().add(Tables.column("Remarks", 180, EmploymentHistoryResponse::remarks));
        history.getColumns().add(Tables.column("Recorded by", 150,
                h -> h.recordedBy() + ", " + Format.dateTime(h.recordedAt())));
        VBox.setVgrow(history, Priority.ALWAYS);
        return content(toolbar(canManage ? action("Record change", this::recordChange) : null), employmentGrid,
                Forms.section("Employment history"), history);
    }

    private Node idsTab() {
        revealIds.getStyleClass().add("button-secondary");
        revealIds.setOnAction(event -> toggleIds());
        Label note = new Label("Numbers are stored encrypted. Viewing the full numbers is recorded in the audit log.");
        note.getStyleClass().add("hint");
        return content(toolbar(canSeeIds ? revealIds : null, canManage ? action("Update", this::editIds) : null),
                idsGrid, note);
    }

    private Node contactsTab() {
        contacts.getColumns().add(Tables.column("Name", 180, EmergencyContactResponse::name));
        contacts.getColumns().add(Tables.column("Relationship", 110, EmergencyContactResponse::relationship));
        contacts.getColumns().add(Tables.column("Phone", 130, EmergencyContactResponse::phoneNumber));
        contacts.getColumns().add(Tables.column("Alternate", 130, EmergencyContactResponse::alternatePhoneNumber));
        contacts.getColumns().add(Tables.column("Address", 200, EmergencyContactResponse::address));
        contacts.getColumns().add(Tables.column("", 70, c -> c.primary() ? "Primary" : ""));
        VBox.setVgrow(contacts, Priority.ALWAYS);
        if (canManage) {
            Tables.onOpen(contacts, this::editContact);
        }
        return content(toolbar(
                canManage ? action("Add", () -> editContact(null)) : null,
                canManage ? selectionAction("Edit", contacts, this::editContact) : null,
                canManage ? selectionAction("Remove", contacts, this::removeContact) : null), contacts);
    }

    private Node compensationTab() {
        rates.getColumns().add(Tables.column("Effective from", 110, r -> Format.date(r.effectiveFrom())));
        rates.getColumns().add(Tables.column("Until", 110, r -> r.effectiveTo() == null ? "Current"
                : Format.date(r.effectiveTo())));
        rates.getColumns().add(Tables.column("Rate type", 90, r -> Format.label(r.rateType())));
        rates.getColumns().add(Tables.column("Amount", 130, r -> Format.peso(r.amount())));
        rates.getColumns().add(Tables.column("Reason", 200, CompensationRateResponse::reason));
        rates.getColumns().add(Tables.column("Recorded by", 170,
                r -> r.recordedBy() + ", " + Format.dateTime(r.recordedAt())));
        VBox.setVgrow(rates, Priority.ALWAYS);
        return content(toolbar(canManagePay ? action("Add rate", this::addRate) : null), rates);
    }

    private Node documentsTab() {
        documents.getColumns().add(Tables.column("Title", 200, EmployeeDocumentResponse::title));
        documents.getColumns().add(Tables.column("Type", 130, d -> Format.label(d.documentType())));
        documents.getColumns().add(Tables.column("File", 180, EmployeeDocumentResponse::fileName));
        documents.getColumns().add(Tables.column("Size", 80, d -> Format.fileSize(d.sizeBytes())));
        documents.getColumns().add(Tables.column("Uploaded", 200,
                d -> d.uploadedBy() + ", " + Format.dateTime(d.uploadedAt())));
        VBox.setVgrow(documents, Priority.ALWAYS);
        Tables.onOpen(documents, this::download);
        return content(toolbar(
                canManageDocs ? action("Upload", this::upload) : null,
                selectionAction("Download", documents, this::download),
                canManageDocs ? selectionAction("Remove", documents, this::removeDocument) : null), documents);
    }

    // ----- loading -----

    private void reload() {
        loading.setLoading(true);
        FxAsync.run(() -> service.get(employeeId), detail -> {
            loading.setLoading(false);
            show(detail);
            loadLists();
        }, this::fail);
    }

    private void show(EmployeeDetailResponse detail) {
        employee = detail;
        idsRevealed = false;
        name.setText(detail.fullName());
        EmploymentInfoResponse job = detail.employment();
        meta.setText(detail.employeeNumber() + "   " + job.positionTitle() + ", " + job.departmentName());
        badge.setStatus(job.employmentStatus());

        personalGrid.getChildren().clear();
        int row = 0;
        Forms.add(personalGrid, row, 0, "First name", Forms.value(detail.firstName()));
        Forms.add(personalGrid, row++, 1, "Middle name", Forms.value(detail.middleName()));
        Forms.add(personalGrid, row, 0, "Last name", Forms.value(detail.lastName()));
        Forms.add(personalGrid, row++, 1, "Suffix", Forms.value(detail.suffix()));
        Forms.add(personalGrid, row, 0, "Birth date", Forms.value(Format.date(detail.birthDate())));
        Forms.add(personalGrid, row++, 1, "Sex", Forms.value(Format.label(detail.sex())));
        Forms.add(personalGrid, row, 0, "Civil status", Forms.value(Format.label(detail.civilStatus())));
        Forms.add(personalGrid, row++, 1, "Nationality", Forms.value(detail.nationality()));
        Forms.add(personalGrid, row, 0, "Mobile", Forms.value(detail.mobileNumber()));
        Forms.add(personalGrid, row++, 1, "Phone", Forms.value(detail.phoneNumber()));
        Forms.wide(personalGrid, row++, "Email", Forms.value(detail.email()));
        Forms.wide(personalGrid, row++, "Address", Forms.value(joinAddress(detail)));

        employmentGrid.getChildren().clear();
        row = 0;
        Forms.add(employmentGrid, row, 0, "Department", Forms.value(job.departmentName()));
        Forms.add(employmentGrid, row++, 1, "Position", Forms.value(job.positionTitle()));
        Forms.add(employmentGrid, row, 0, "Employment type", Forms.value(Format.label(job.employmentType())));
        Forms.add(employmentGrid, row++, 1, "Status", Forms.value(Format.label(job.employmentStatus())));
        Forms.add(employmentGrid, row, 0, "Hire date", Forms.value(Format.date(job.hireDate())));
        Forms.add(employmentGrid, row++, 1, "Regularized", Forms.value(Format.date(job.regularizationDate())));
        Forms.add(employmentGrid, row++, 0, "Supervisor", Forms.value(job.supervisorName()));
        if (job.separationDate() != null) {
            Forms.add(employmentGrid, row, 0, "Separation date", Forms.value(Format.date(job.separationDate())));
            Forms.add(employmentGrid, row++, 1, "Reason", Forms.value(job.separationReason()));
        }
        showIds(detail.governmentIds());
    }

    private void showIds(GovernmentIdsResponse ids) {
        idsGrid.getChildren().clear();
        Forms.add(idsGrid, 0, 0, "TIN", Forms.value(ids.tin()));
        Forms.add(idsGrid, 0, 1, "SSS", Forms.value(ids.sss()));
        Forms.add(idsGrid, 1, 0, "PhilHealth", Forms.value(ids.philhealth()));
        Forms.add(idsGrid, 1, 1, "Pag-IBIG MID", Forms.value(ids.pagibig()));
        revealIds.setText(ids.masked() ? "Show full numbers" : "Hide numbers");
    }

    private void loadLists() {
        FxAsync.run(() -> service.history(employeeId), list -> history.getItems().setAll(list), this::fail);
        FxAsync.run(() -> service.contacts(employeeId), list -> contacts.getItems().setAll(list), this::fail);
        if (canReadPay) {
            FxAsync.run(() -> service.compensation(employeeId), list -> rates.getItems().setAll(list), this::fail);
        }
        if (canReadDocs) {
            FxAsync.run(() -> service.documents(employeeId), list -> documents.getItems().setAll(list), this::fail);
        }
    }

    // ----- actions -----

    private void editPersonal() {
        new PersonalInfoDialog(window(), service, employee).showAndWait().ifPresent(updated -> {
            show(updated);
            notification.show(NotificationBar.Kind.SUCCESS, "Personal information saved.");
        });
    }

    private void recordChange() {
        FxAsync.run(() -> OrgSnapshot.load(organization), org ->
                new EmploymentChangeDialog(window(), service, employee, org.departments(), org.positions())
                        .showAndWait().ifPresent(updated -> {
                            show(updated);
                            loadLists();
                            notification.show(NotificationBar.Kind.SUCCESS, "Employment change recorded.");
                        }), this::fail);
    }

    private void toggleIds() {
        if (idsRevealed) {
            idsRevealed = false;
            showIds(employee.governmentIds());
            return;
        }
        revealIds.setDisable(true);
        FxAsync.run(() -> service.revealGovernmentIds(employeeId), ids -> {
            revealIds.setDisable(false);
            idsRevealed = true;
            showIds(ids);
        }, error -> {
            revealIds.setDisable(false);
            fail(error);
        });
    }

    private void editIds() {
        new GovernmentIdsDialog(window(), service, employee).showAndWait().ifPresent(updated -> {
            show(updated);
            notification.show(NotificationBar.Kind.SUCCESS, "Government IDs saved.");
        });
    }

    private void editContact(EmergencyContactResponse existing) {
        new EmergencyContactDialog(window(), service, employeeId, existing).showAndWait().ifPresent(saved -> {
            loadLists();
            notification.show(NotificationBar.Kind.SUCCESS, "Emergency contact saved.");
        });
    }

    private void removeContact(EmergencyContactResponse contact) {
        if (Dialogs.confirm(window(), "Remove emergency contact", "Remove " + contact.name()
                + " from this employee's emergency contacts?", "Remove")) {
            FxAsync.run(() -> {
                service.deleteContact(employeeId, contact.id());
                return null;
            }, ignored -> loadLists(), this::fail);
        }
    }

    private void addRate() {
        var current = rates.getItems().isEmpty() ? null : rates.getItems().getFirst().rateType();
        new CompensationRateDialog(window(), service, employeeId, current).showAndWait().ifPresent(saved -> {
            loadLists();
            notification.show(NotificationBar.Kind.SUCCESS, "Pay rate effective " + Format.date(saved.effectiveFrom())
                    + " saved.");
        });
    }

    private void upload() {
        new UploadDocumentDialog(window(), service, employeeId).showAndWait().ifPresent(saved -> {
            loadLists();
            notification.show(NotificationBar.Kind.SUCCESS, saved.fileName() + " uploaded.");
        });
    }

    private void download(EmployeeDocumentResponse document) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save document");
        chooser.setInitialFileName(document.fileName());
        File target = chooser.showSaveDialog(window());
        if (target == null) {
            return;
        }
        FxAsync.run(() -> {
            Files.write(target.toPath(), service.download(employeeId, document.id()));
            return target;
        }, saved -> notification.show(NotificationBar.Kind.SUCCESS, "Saved to " + saved.getAbsolutePath()),
                this::fail);
    }

    private void removeDocument(EmployeeDocumentResponse document) {
        if (Dialogs.confirm(window(), "Remove document", "Remove \"" + document.title()
                + "\"? It will no longer be listed; the stored copy is kept for records retention.", "Remove")) {
            FxAsync.run(() -> {
                service.deleteDocument(employeeId, document.id());
                return null;
            }, ignored -> loadLists(), this::fail);
        }
    }

    // ----- helpers -----

    private void fail(Throwable error) {
        loading.setLoading(false);
        notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
    }

    private static String joinAddress(EmployeeDetailResponse e) {
        return java.util.stream.Stream.of(e.addressLine(), e.city(), e.province(), e.postalCode())
                .filter(part -> part != null && !part.isBlank())
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static Tab tab(String title, Node content) {
        return new Tab(title, content);
    }

    private static VBox content(Node... children) {
        VBox box = new VBox();
        box.getStyleClass().add("tab-content");
        for (Node child : children) {
            if (child != null) {
                box.getChildren().add(child);
            }
        }
        return box;
    }

    private static HBox toolbar(Button... buttons) {
        HBox bar = new HBox();
        bar.getStyleClass().add("toolbar");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        bar.getChildren().add(spacer);
        for (Button button : buttons) {
            if (button != null) {
                bar.getChildren().add(button);
            }
        }
        return bar;
    }

    private static Button action(String text, Runnable handler) {
        Button button = new Button(text);
        button.getStyleClass().add("button-secondary");
        button.setOnAction(event -> handler.run());
        return button;
    }

    private static <T> Button selectionAction(String text, TableView<T> table, java.util.function.Consumer<T> handler) {
        Button button = new Button(text);
        button.getStyleClass().add("button-secondary");
        button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        button.setOnAction(event -> handler.accept(table.getSelectionModel().getSelectedItem()));
        return button;
    }

    private Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Employee";
    }

    @Override
    public String description() {
        return "Employee record";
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

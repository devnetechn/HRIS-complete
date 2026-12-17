package com.company.hris.desktop.views.employee;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.common.PageResponse;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.PaginationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** Searchable employee directory. Opens profiles in the same content area. */
public class EmployeesView implements View {

    private static final int PAGE_SIZE = 50;

    private final EmployeeService employees;
    private final OrganizationService organization;
    private final CurrentUserResponse user;
    private final Consumer<View> navigator;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final TextField search = new TextField();
    private final ComboBox<DepartmentResponse> department = Forms.combo(List.of(), DepartmentResponse::name);
    private final ComboBox<EmploymentStatus> status = Forms.enumCombo(Arrays.asList(EmploymentStatus.values()));
    private final TableView<EmployeeSummaryResponse> table =
            Tables.table("No employees found", "No employee records match the current search.");
    private final LoadingPane loading = new LoadingPane(table);
    private final PaginationBar pagination = new PaginationBar(this::load);
    private int currentPage;

    public EmployeesView(EmployeeService employees, OrganizationService organization, CurrentUserResponse user,
                         Consumer<View> navigator) {
        this.employees = employees;
        this.organization = organization;
        this.user = user;
        this.navigator = navigator;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        search.setPromptText("Name or employee number");
        search.setOnAction(event -> load(0));
        department.setPromptText("All departments");
        status.setPromptText("All statuses");
        department.setMaxWidth(220);
        status.setMaxWidth(180);
        department.setOnAction(event -> load(0));
        status.setOnAction(event -> load(0));
        Button apply = new Button("Search");
        apply.getStyleClass().add("button-primary");
        apply.setOnAction(event -> load(0));
        Button clear = new Button("Clear");
        clear.getStyleClass().add("button-secondary");
        clear.setOnAction(event -> {
            search.clear();
            department.setValue(null);
            status.setValue(null);
            load(0);
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox filters = new HBox(8, search, department, status, apply, clear, spacer);
        filters.setAlignment(Pos.CENTER_LEFT);
        filters.getStyleClass().add("filter-bar");
        if (user.hasPermission(PermissionCodes.EMPLOYEE_MANAGE)) {
            Button create = new Button("New employee");
            create.getStyleClass().add("button-primary");
            create.setOnAction(event -> createEmployee());
            filters.getChildren().add(create);
        }

        table.getColumns().add(Tables.column("Employee no.", 110, EmployeeSummaryResponse::employeeNumber));
        table.getColumns().add(Tables.column("Name", 230, EmployeeSummaryResponse::fullName));
        table.getColumns().add(Tables.column("Department", 170, EmployeeSummaryResponse::departmentName));
        table.getColumns().add(Tables.column("Position", 170, EmployeeSummaryResponse::positionTitle));
        table.getColumns().add(Tables.column("Type", 110, e -> Format.label(e.employmentType())));
        table.getColumns().add(Tables.column("Status", 100, e -> Format.label(e.employmentStatus())));
        table.getColumns().add(Tables.column("Hire date", 110, e -> Format.date(e.hireDate())));
        Tables.onOpen(table, this::open);

        VBox.setVgrow(loading, Priority.ALWAYS);
        root.getChildren().addAll(notification, filters, loading, pagination);
    }

    private void load(int page) {
        loading.setLoading(true);
        String query = search.getText();
        DepartmentResponse dept = department.getValue();
        EmploymentStatus selectedStatus = status.getValue();
        FxAsync.run(() -> employees.search(query, dept == null ? null : dept.id(), selectedStatus, page, PAGE_SIZE),
                this::showPage, error -> {
                    loading.setLoading(false);
                    notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
                });
    }

    private void showPage(PageResponse<EmployeeSummaryResponse> result) {
        loading.setLoading(false);
        currentPage = result.page();
        table.getItems().setAll(result.items());
        pagination.update(result.page(), result.size(), result.totalItems(), result.totalPages());
    }

    private void loadDepartments() {
        FxAsync.run(organization::departments, list -> {
            DepartmentResponse selected = department.getValue();
            department.getItems().setAll(list);
            if (selected != null) {
                list.stream().filter(d -> d.id().equals(selected.id())).findFirst().ifPresent(department::setValue);
            }
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private void open(EmployeeSummaryResponse employee) {
        navigator.accept(new EmployeeProfileView(employee.id(), employees, organization, user,
                () -> navigator.accept(this)));
    }

    private void createEmployee() {
        loading.setLoading(true);
        FxAsync.run(() -> OrgSnapshot.load(organization), org -> {
            loading.setLoading(false);
            if (!org.hasActivePosition()) {
                notification.show(NotificationBar.Kind.WARNING,
                        "Add at least one department and position (Departments & Positions) before adding employees.");
                return;
            }
            new CreateEmployeeDialog(root.getScene().getWindow(), employees, org.departments(), org.positions(),
                    user.hasPermission(PermissionCodes.COMPENSATION_MANAGE))
                    .showAndWait().ifPresent(created -> {
                        notification.show(NotificationBar.Kind.SUCCESS,
                                created.fullName() + " was added as " + created.employeeNumber() + ".");
                        navigator.accept(new EmployeeProfileView(created.id(), employees, organization, user,
                                () -> navigator.accept(this)));
                    });
        }, error -> {
            loading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    @Override
    public String title() {
        return "Employees";
    }

    @Override
    public String description() {
        return "Employee records, employment history and documents";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        loadDepartments();
        load(currentPage);
    }
}

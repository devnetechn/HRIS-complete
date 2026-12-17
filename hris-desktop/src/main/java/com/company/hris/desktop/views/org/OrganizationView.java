package com.company.hris.desktop.views.org;

import java.util.List;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** Departments and the positions within each department. */
public class OrganizationView implements View {

    private final OrganizationService service;
    private final boolean canManage;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final TableView<DepartmentResponse> departments =
            Tables.table("No departments yet", "Create the company's departments to start adding employees.");
    private final TableView<PositionResponse> positions =
            Tables.table("No positions", "Select a department, then add its positions.");
    private final LoadingPane departmentsLoading = new LoadingPane(departments);
    private final LoadingPane positionsLoading = new LoadingPane(positions);
    private final Label positionsTitle = new Label("Positions");
    private final Button editDepartment = new Button("Edit");
    private final Button newPosition = new Button("New position");
    private final Button editPosition = new Button("Edit");

    public OrganizationView(OrganizationService service, boolean canManage) {
        this.service = service;
        this.canManage = canManage;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        departments.getColumns().add(Tables.column("Code", 90, DepartmentResponse::code));
        departments.getColumns().add(Tables.column("Name", 220, DepartmentResponse::name));
        departments.getColumns().add(Tables.column("Employees", 90, d -> String.valueOf(d.activeEmployeeCount())));
        departments.getColumns().add(Tables.column("Status", 80, d -> d.active() ? "Active" : "Inactive"));
        positions.getColumns().add(Tables.column("Title", 240, PositionResponse::title));
        positions.getColumns().add(Tables.column("Employees", 90, p -> String.valueOf(p.activeEmployeeCount())));
        positions.getColumns().add(Tables.column("Status", 80, p -> p.active() ? "Active" : "Inactive"));

        Button newDepartment = new Button("New department");
        newDepartment.getStyleClass().add("button-primary");
        newDepartment.setOnAction(event -> editDepartment(null));
        editDepartment.getStyleClass().add("button-secondary");
        editDepartment.setOnAction(event -> editDepartment(departments.getSelectionModel().getSelectedItem()));
        newPosition.getStyleClass().add("button-primary");
        newPosition.setOnAction(event -> editPosition(null));
        editPosition.getStyleClass().add("button-secondary");
        editPosition.setOnAction(event -> editPosition(positions.getSelectionModel().getSelectedItem()));

        departments.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            updateButtons();
            loadPositions(selected);
        });
        positions.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> updateButtons());
        if (canManage) {
            Tables.onOpen(departments, this::editDepartment);
            Tables.onOpen(positions, this::editPosition);
        }

        VBox departmentPanel = panel(new Label("Departments"), departmentsLoading, newDepartment, editDepartment);
        VBox positionPanel = panel(positionsTitle, positionsLoading, newPosition, editPosition);
        HBox panels = new HBox(departmentPanel, positionPanel);
        panels.getStyleClass().add("split-panels");
        HBox.setHgrow(departmentPanel, Priority.ALWAYS);
        HBox.setHgrow(positionPanel, Priority.ALWAYS);
        departmentPanel.setPrefWidth(520);
        positionPanel.setPrefWidth(440);
        VBox.setVgrow(panels, Priority.ALWAYS);
        root.getChildren().addAll(notification, panels);
        updateButtons();
    }

    private VBox panel(Label title, Node table, Button... actions) {
        title.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, title, spacer);
        header.getStyleClass().add("toolbar");
        if (canManage) {
            header.getChildren().addAll(actions);
        }
        VBox panel = new VBox(10, header, table);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(table, Priority.ALWAYS);
        return panel;
    }

    private void updateButtons() {
        DepartmentResponse department = departments.getSelectionModel().getSelectedItem();
        editDepartment.setDisable(department == null);
        newPosition.setDisable(department == null || !department.active());
        editPosition.setDisable(positions.getSelectionModel().getSelectedItem() == null);
    }

    private void loadDepartments(java.util.UUID reselect) {
        departmentsLoading.setLoading(true);
        FxAsync.run(service::departments, list -> {
            departmentsLoading.setLoading(false);
            departments.getItems().setAll(list);
            list.stream().filter(d -> d.id().equals(reselect)).findFirst()
                    .ifPresentOrElse(d -> departments.getSelectionModel().select(d),
                            () -> loadPositions(null));
        }, error -> {
            departmentsLoading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void loadPositions(DepartmentResponse department) {
        positions.getItems().clear();
        if (department == null) {
            positionsTitle.setText("Positions");
            return;
        }
        positionsTitle.setText("Positions in " + department.name());
        positionsLoading.setLoading(true);
        FxAsync.run(() -> service.positions(department.id()), list -> {
            positionsLoading.setLoading(false);
            positions.getItems().setAll(list);
        }, error -> {
            positionsLoading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void editDepartment(DepartmentResponse existing) {
        new DepartmentDialog(window(), service, existing).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Department " + saved.name() + " saved.");
            loadDepartments(saved.id());
        });
    }

    private void editPosition(PositionResponse existing) {
        DepartmentResponse department = departments.getSelectionModel().getSelectedItem();
        List<DepartmentResponse> all = List.copyOf(departments.getItems());
        new PositionDialog(window(), service, all, department, existing).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Position " + saved.title() + " saved.");
            loadDepartments(saved.departmentId());
        });
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Departments & Positions";
    }

    @Override
    public String description() {
        return "Company structure used for employee records";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        DepartmentResponse selected = departments.getSelectionModel().getSelectedItem();
        loadDepartments(selected == null ? null : selected.id());
    }
}

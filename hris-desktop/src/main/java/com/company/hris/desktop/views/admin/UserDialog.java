package com.company.hris.desktop.views.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Window;

import com.company.hris.contracts.admin.CreateUserRequest;
import com.company.hris.contracts.admin.RoleResponse;
import com.company.hris.contracts.admin.UpdateUserRequest;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.UserAdminService;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.employee.EmployeePickerDialog;

/**
 * Creates an account (with its roles) or edits an account's name, email and linked employee. The
 * result is the saved account; for a new account the caller shows the temporary password.
 */
class UserDialog extends FormDialog<Object> {

    private final UserAdminService service;
    private final UserResponse existing;
    private final TextField username = Forms.text("letters, digits, dot, dash or underscore");
    private final TextField displayName = Forms.text("Full name shown in the app");
    private final TextField email = Forms.text("Optional");
    private final Label employeeLabel = new Label("Not linked");
    private final List<CheckBox> roleBoxes = new ArrayList<>();
    private UUID employeeId;

    UserDialog(Window owner, UserAdminService service, EmployeeService employees, List<RoleResponse> roles,
               UserResponse existing) {
        super(owner, existing == null ? "New user account" : "Edit user account",
                existing == null ? "Create account" : "Save");
        this.service = service;
        this.existing = existing;
        GridPane grid = Forms.grid();
        int row = 0;
        if (existing == null) {
            Forms.wide(grid, row++, "Username", username);
        } else {
            Forms.wide(grid, row++, "Username", Forms.value(existing.username()));
            displayName.setText(existing.displayName());
            email.setText(existing.email() == null ? "" : existing.email());
            employeeId = existing.employeeId();
            if (existing.employeeId() != null) {
                employeeLabel.setText(existing.employeeName() + "   " + existing.employeeNumber());
            }
        }
        Forms.wide(grid, row++, "Display name", displayName);
        Forms.wide(grid, row++, "Email", email);

        Button clear = new Button("Remove link");
        clear.getStyleClass().add("button-secondary");
        clear.setDisable(employeeId == null);
        Button choose = new Button("Choose...");
        choose.getStyleClass().add("button-secondary");
        choose.setOnAction(event -> new EmployeePickerDialog(getDialogPane().getScene().getWindow(), employees, null,
                "Link to employee", true).showAndWait().ifPresent(selected -> {
                    employeeId = selected.id();
                    employeeLabel.setText(selected.fullName() + "   " + selected.employeeNumber());
                    clear.setDisable(false);
                }));
        clear.setOnAction(event -> {
            employeeId = null;
            employeeLabel.setText("Not linked");
            clear.setDisable(true);
        });
        HBox employee = new HBox(8, employeeLabel, choose, clear);
        employee.setAlignment(Pos.CENTER_LEFT);
        Forms.wide(grid, row++, "Employee", employee);

        if (existing == null) {
            FlowPane boxes = new FlowPane(16, 8);
            for (RoleResponse role : roles) {
                CheckBox box = new CheckBox(role.name());
                box.setUserData(role.code());
                roleBoxes.add(box);
                boxes.getChildren().add(box);
            }
            Forms.wide(grid, row++, "Roles", boxes);
            Label hint = new Label("A temporary password is created. Give it to the user in person; they must "
                    + "change it when they first sign in.");
            hint.getStyleClass().add("hint");
            hint.setWrapText(true);
            Forms.wide(grid, row, "", hint);
        }
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<Object> submit() {
        String name = Forms.required(Forms.read(displayName), "Enter the display name.");
        String mail = Forms.read(email);
        if (existing != null) {
            UpdateUserRequest request = new UpdateUserRequest(name, mail, employeeId, existing.version());
            return () -> service.update(existing.id(), request);
        }
        String login = Forms.required(Forms.read(username), "Enter the username.");
        List<String> roles = roleBoxes.stream().filter(CheckBox::isSelected).map(b -> (String) b.getUserData()).toList();
        if (roles.isEmpty()) {
            throw new IllegalArgumentException("Choose at least one role.");
        }
        CreateUserRequest request = new CreateUserRequest(login, name, mail, roles, employeeId);
        return () -> service.create(request);
    }
}

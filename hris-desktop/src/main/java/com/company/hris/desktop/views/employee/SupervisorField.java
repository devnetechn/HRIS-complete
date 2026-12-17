package com.company.hris.desktop.views.employee;

import java.util.UUID;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

import com.company.hris.desktop.services.EmployeeService;

/** Shows the chosen supervisor with Choose / Clear buttons. */
class SupervisorField extends HBox {

    private final Label name = new Label("None");
    private UUID supervisorId;

    SupervisorField(EmployeeService service, UUID excludeEmployee) {
        super(8);
        setAlignment(Pos.CENTER_LEFT);
        Button choose = new Button("Choose...");
        choose.getStyleClass().add("button-secondary");
        Button clear = new Button("Clear");
        clear.getStyleClass().add("button-link");
        choose.setOnAction(event -> new EmployeePickerDialog(getScene().getWindow(), service, excludeEmployee)
                .showAndWait().ifPresent(picked -> set(picked.id(), picked.fullName())));
        clear.setOnAction(event -> set(null, null));
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        getChildren().addAll(name, choose, clear);
    }

    void set(UUID id, String displayName) {
        supervisorId = id;
        name.setText(id == null ? "None" : displayName);
    }

    UUID supervisorId() {
        return supervisorId;
    }
}

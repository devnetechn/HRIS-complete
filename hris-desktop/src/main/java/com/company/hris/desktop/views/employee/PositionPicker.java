package com.company.hris.desktop.views.employee;

import java.util.List;
import java.util.UUID;

import javafx.scene.control.ComboBox;

import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.components.Forms;

/** Department + position combo boxes; positions follow the selected department. Active entries only. */
class PositionPicker {

    private final ComboBox<DepartmentResponse> department;
    private final ComboBox<PositionResponse> position;
    private final List<PositionResponse> positions;

    PositionPicker(List<DepartmentResponse> departments, List<PositionResponse> positions) {
        this.positions = positions.stream().filter(PositionResponse::active).toList();
        this.department = Forms.combo(departments.stream().filter(DepartmentResponse::active).toList(),
                DepartmentResponse::name);
        this.position = Forms.combo(List.of(), PositionResponse::title);
        department.setPromptText("Select department");
        position.setPromptText("Select position");
        department.valueProperty().addListener((obs, old, selected) -> {
            position.getItems().setAll(selected == null ? List.of()
                    : this.positions.stream().filter(p -> p.departmentId().equals(selected.id())).toList());
            position.setValue(null);
        });
    }

    void select(UUID departmentId, UUID positionId) {
        department.getItems().stream().filter(d -> d.id().equals(departmentId)).findFirst()
                .ifPresent(department::setValue);
        position.getItems().stream().filter(p -> p.id().equals(positionId)).findFirst()
                .ifPresent(position::setValue);
    }

    ComboBox<DepartmentResponse> department() {
        return department;
    }

    ComboBox<PositionResponse> position() {
        return position;
    }

    PositionResponse selected() {
        return position.getValue();
    }
}

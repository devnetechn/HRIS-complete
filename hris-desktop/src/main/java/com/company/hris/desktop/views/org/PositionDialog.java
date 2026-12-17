package com.company.hris.desktop.views.org;

import java.util.List;

import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionRequest;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.util.FxAsync;

class PositionDialog extends FormDialog<PositionResponse> {

    private final OrganizationService service;
    private final PositionResponse existing;
    private final ComboBox<DepartmentResponse> department;
    private final TextField title = Forms.text("e.g. Payroll Officer");
    private final TextArea description = Forms.area("Optional");
    private final CheckBox active = new CheckBox("Active");

    PositionDialog(Window owner, OrganizationService service, List<DepartmentResponse> departments,
                   DepartmentResponse selectedDepartment, PositionResponse existing) {
        super(owner, existing == null ? "New position" : "Edit position", "Save");
        this.service = service;
        this.existing = existing;
        department = Forms.combo(departments.stream().filter(d -> d.active() || existing != null).toList(),
                DepartmentResponse::name);
        active.setSelected(true);
        if (existing != null) {
            departments.stream().filter(d -> d.id().equals(existing.departmentId())).findFirst()
                    .ifPresent(department::setValue);
            department.setDisable(true);
            title.setText(existing.title());
            description.setText(existing.description());
            active.setSelected(existing.active());
        } else if (selectedDepartment != null && selectedDepartment.active()) {
            department.setValue(selectedDepartment);
        }
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Department", department);
        Forms.wide(grid, 1, "Title", title);
        Forms.wide(grid, 2, "Description", description);
        Forms.wide(grid, 3, "Status", active);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<PositionResponse> submit() {
        DepartmentResponse selected = Forms.required(department.getValue(), "Select the department.");
        PositionRequest request = new PositionRequest(selected.id(),
                Forms.required(Forms.read(title), "Enter the position title."),
                Forms.read(description), active.isSelected(), existing == null ? null : existing.version());
        return () -> service.savePosition(existing == null ? null : existing.id(), request);
    }
}

package com.company.hris.desktop.views.org;

import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.org.DepartmentRequest;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.util.FxAsync;

class DepartmentDialog extends FormDialog<DepartmentResponse> {

    private final OrganizationService service;
    private final DepartmentResponse existing;
    private final TextField code = Forms.text("e.g. HR, ACCTG, OPS");
    private final TextField name = Forms.text("e.g. Human Resources");
    private final TextArea description = Forms.area("Optional");
    private final CheckBox active = new CheckBox("Active");

    DepartmentDialog(Window owner, OrganizationService service, DepartmentResponse existing) {
        super(owner, existing == null ? "New department" : "Edit department", "Save");
        this.service = service;
        this.existing = existing;
        active.setSelected(true);
        if (existing != null) {
            code.setText(existing.code());
            name.setText(existing.name());
            description.setText(existing.description());
            active.setSelected(existing.active());
        }
        GridPane grid = Forms.grid();
        Forms.add(grid, 0, 0, "Code", code);
        Forms.add(grid, 0, 1, "Status", active);
        Forms.wide(grid, 1, "Name", name);
        Forms.wide(grid, 2, "Description", description);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<DepartmentResponse> submit() {
        DepartmentRequest request = new DepartmentRequest(
                Forms.required(Forms.read(code), "Enter the department code."),
                Forms.required(Forms.read(name), "Enter the department name."),
                Forms.read(description), active.isSelected(), existing == null ? null : existing.version());
        return () -> service.saveDepartment(existing == null ? null : existing.id(), request);
    }
}

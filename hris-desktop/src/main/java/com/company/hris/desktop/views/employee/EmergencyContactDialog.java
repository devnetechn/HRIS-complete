package com.company.hris.desktop.views.employee;

import java.util.UUID;

import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmergencyContactRequest;
import com.company.hris.contracts.employee.EmergencyContactResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.FxAsync;

class EmergencyContactDialog extends FormDialog<EmergencyContactResponse> {

    private final EmployeeService service;
    private final UUID employeeId;
    private final EmergencyContactResponse existing;
    private final TextField name = Forms.text("");
    private final TextField relationship = Forms.text("e.g. Spouse, Parent");
    private final TextField phone = Forms.text("09XX XXX XXXX");
    private final TextField alternate = Forms.text("Optional");
    private final TextField address = Forms.text("Optional");
    private final CheckBox primary = new CheckBox("Primary contact");

    EmergencyContactDialog(Window owner, EmployeeService service, UUID employeeId, EmergencyContactResponse existing) {
        super(owner, existing == null ? "Add emergency contact" : "Edit emergency contact", "Save");
        this.service = service;
        this.employeeId = employeeId;
        this.existing = existing;
        if (existing != null) {
            name.setText(existing.name());
            relationship.setText(existing.relationship());
            phone.setText(existing.phoneNumber());
            alternate.setText(existing.alternatePhoneNumber());
            address.setText(existing.address());
            primary.setSelected(existing.primary());
        }
        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Name", name);
        Forms.add(grid, 1, 0, "Relationship", relationship);
        Forms.add(grid, 1, 1, "", primary);
        Forms.add(grid, 2, 0, "Phone", phone);
        Forms.add(grid, 2, 1, "Alternate phone", alternate);
        Forms.wide(grid, 3, "Address", address);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<EmergencyContactResponse> submit() {
        EmergencyContactRequest request = new EmergencyContactRequest(
                Forms.required(Forms.read(name), "Enter the contact's name."),
                Forms.required(Forms.read(relationship), "Enter the relationship."),
                Forms.required(Forms.read(phone), "Enter a phone number."),
                Forms.read(alternate), Forms.read(address), primary.isSelected());
        return () -> service.saveContact(employeeId, existing == null ? null : existing.id(), request);
    }
}

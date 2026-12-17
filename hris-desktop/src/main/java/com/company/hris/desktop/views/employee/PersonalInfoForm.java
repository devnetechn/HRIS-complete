package com.company.hris.desktop.views.employee;

import java.time.LocalDate;
import java.util.List;

import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

import com.company.hris.contracts.employee.CivilStatus;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.PersonalInfoRequest;
import com.company.hris.contracts.employee.Sex;
import com.company.hris.desktop.components.Forms;

/** Personal details fields, used by both "New employee" and "Edit personal information". */
class PersonalInfoForm {

    final TextField firstName = Forms.text("");
    final TextField middleName = Forms.text("Optional");
    final TextField lastName = Forms.text("");
    final TextField suffix = Forms.text("Jr., III (optional)");
    final DatePicker birthDate = new DatePicker();
    final ComboBox<Sex> sex = Forms.enumCombo(List.of(Sex.values()));
    final ComboBox<CivilStatus> civilStatus = Forms.enumCombo(List.of(CivilStatus.values()));
    final TextField nationality = Forms.text("e.g. Filipino");
    final TextField email = Forms.text("name@example.com");
    final TextField mobile = Forms.text("09XX XXX XXXX");
    final TextField phone = Forms.text("Optional");
    final TextField address = Forms.text("House no., street, barangay");
    final TextField city = Forms.text("City / municipality");
    final TextField province = Forms.text("");
    final TextField postalCode = Forms.text("4 digits");

    PersonalInfoForm() {
        birthDate.setPromptText("MM/DD/YYYY");
        birthDate.setMaxWidth(Double.MAX_VALUE);
    }

    /** Adds the fields starting at {@code row}; returns the next free row. */
    int addTo(GridPane grid, int row) {
        Forms.add(grid, row, 0, "First name", firstName);
        Forms.add(grid, row++, 1, "Middle name", middleName);
        Forms.add(grid, row, 0, "Last name", lastName);
        Forms.add(grid, row++, 1, "Suffix", suffix);
        Forms.add(grid, row, 0, "Birth date", birthDate);
        Forms.add(grid, row++, 1, "Sex", sex);
        Forms.add(grid, row, 0, "Civil status", civilStatus);
        Forms.add(grid, row++, 1, "Nationality", nationality);
        Forms.add(grid, row, 0, "Mobile number", mobile);
        Forms.add(grid, row++, 1, "Phone number", phone);
        Forms.wide(grid, row++, "Email", email);
        Forms.wide(grid, row++, "Address", address);
        Forms.add(grid, row, 0, "City", city);
        Forms.add(grid, row++, 1, "Province", province);
        Forms.add(grid, row++, 0, "ZIP code", postalCode);
        return row;
    }

    void fill(EmployeeDetailResponse e) {
        firstName.setText(e.firstName());
        middleName.setText(e.middleName());
        lastName.setText(e.lastName());
        suffix.setText(e.suffix());
        birthDate.setValue(e.birthDate());
        sex.setValue(e.sex());
        civilStatus.setValue(e.civilStatus());
        nationality.setText(e.nationality());
        email.setText(e.email());
        mobile.setText(e.mobileNumber());
        phone.setText(e.phoneNumber());
        address.setText(e.addressLine());
        city.setText(e.city());
        province.setText(e.province());
        postalCode.setText(e.postalCode());
    }

    PersonalInfoRequest read(Long version) {
        Forms.required(Forms.read(firstName), "Enter the first name.");
        Forms.required(Forms.read(lastName), "Enter the last name.");
        LocalDate birth = Forms.required(readDate(birthDate), "Enter the birth date.");
        Forms.required(sex.getValue(), "Select the sex.");
        Forms.required(civilStatus.getValue(), "Select the civil status.");
        return new PersonalInfoRequest(Forms.read(firstName), Forms.read(middleName), Forms.read(lastName),
                Forms.read(suffix), birth, sex.getValue(), civilStatus.getValue(), Forms.read(nationality),
                Forms.read(email), Forms.read(mobile), Forms.read(phone), Forms.read(address), Forms.read(city),
                Forms.read(province), Forms.read(postalCode), version);
    }

    /** DatePicker only commits typed text on Enter/focus loss; parse the editor text as well. */
    static LocalDate readDate(DatePicker picker) {
        return Forms.date(picker);
    }
}

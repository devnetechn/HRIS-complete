package com.company.hris.desktop.views.payroll;

import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.CompanyProfileRequest;
import com.company.hris.contracts.payroll.CompanyProfileResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.util.FxAsync;

/** The company details printed on payslips. */
class CompanyProfileDialog extends FormDialog<CompanyProfileResponse> {

    private final PayrollService service;
    private final TextField registeredName = Forms.text("As registered with SEC or DTI");
    private final TextField tradeName = Forms.text("Optional");
    private final TextField tin = Forms.text("000-000-000-000");
    private final TextField sss = Forms.text("Employer number");
    private final TextField philhealth = Forms.text("Employer number");
    private final TextField pagibig = Forms.text("Employer number");
    private final TextField address = Forms.text("Street, barangay");
    private final TextField city = Forms.text("");
    private final TextField province = Forms.text("");
    private final TextField postal = Forms.text("");
    private final TextField phone = Forms.text("");
    private final TextField email = Forms.text("");

    CompanyProfileDialog(Window owner, PayrollService service, CompanyProfileResponse current) {
        super(owner, "Company profile", "Save profile");
        this.service = service;
        registeredName.setText(current.registeredName());
        tradeName.setText(current.tradeName());
        tin.setText(current.tin());
        sss.setText(current.sssEmployerNo());
        philhealth.setText(current.philhealthEmployerNo());
        pagibig.setText(current.pagibigEmployerNo());
        address.setText(current.addressLine());
        city.setText(current.city());
        province.setText(current.province());
        postal.setText(current.postalCode());
        phone.setText(current.phone());
        email.setText(current.email());

        GridPane grid = Forms.grid();
        Forms.wide(grid, 0, "Registered name", registeredName);
        Forms.add(grid, 1, 0, "Trade name", tradeName);
        Forms.add(grid, 1, 1, "TIN", tin);
        Forms.add(grid, 2, 0, "SSS employer no.", sss);
        Forms.add(grid, 2, 1, "PhilHealth employer no.", philhealth);
        Forms.add(grid, 3, 0, "Pag-IBIG employer no.", pagibig);
        Forms.wide(grid, 4, "Address", address);
        Forms.add(grid, 5, 0, "City or municipality", city);
        Forms.add(grid, 5, 1, "Province", province);
        Forms.add(grid, 6, 0, "Postal code", postal);
        Forms.add(grid, 6, 1, "Phone", phone);
        Forms.wide(grid, 7, "Email", email);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<CompanyProfileResponse> submit() {
        CompanyProfileRequest request = new CompanyProfileRequest(
                Forms.required(Forms.read(registeredName), "Enter the registered name."), Forms.read(tradeName),
                Forms.read(tin), Forms.read(sss), Forms.read(philhealth), Forms.read(pagibig), Forms.read(address),
                Forms.read(city), Forms.read(province), Forms.read(postal), Forms.read(phone), Forms.read(email));
        return () -> service.saveCompany(request);
    }
}

package com.company.hris.desktop.views.payroll;

import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.contracts.payroll.PayLineCategory;
import com.company.hris.contracts.payroll.PayLineResponse;
import com.company.hris.contracts.payroll.PayrollDetailResponse;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.util.Format;

/** One employee's pay lines, totals and notes. */
class PayDetailDialog extends Dialog<Void> {

    PayDetailDialog(Window owner, PayrollDetailResponse d) {
        initOwner(owner);
        setTitle("Pay details");
        setHeaderText(d.employeeName() + "   " + d.employeeNumber());
        setResizable(true);
        if (owner != null && owner.getScene() != null) {
            getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        Label rate = new Label(Format.orDash(d.departmentName()) + ", " + Format.orDash(d.positionTitle())
                + "   Rate " + Format.money(d.rateAmount()) + " " + Format.label(d.rateType()).toLowerCase()
                + "   Daily rate " + Format.money(d.dailyRate()) + "   Contribution basis "
                + Format.money(d.monthlyBasis()) + " a month");
        rate.getStyleClass().add("hint");
        rate.setWrapText(true);

        TableView<PayLineResponse> lines = Tables.table("No pay lines", "");
        lines.getColumns().add(Tables.column("Line", 260, l -> l.label()));
        lines.getColumns().add(Tables.column("Kind", 120, PayDetailDialog::kind));
        lines.getColumns().add(Tables.column("Quantity", 90, l -> l.quantity() == null ? ""
                : Format.days(l.quantity()) + (l.quantity().compareTo(java.math.BigDecimal.ONE) == 0
                ? ("HOURS".equals(l.unit()) ? " hr" : " day") : ("HOURS".equals(l.unit()) ? " hrs" : " days"))));
        lines.getColumns().add(PayrollText.amount("Amount", 120, PayLineResponse::amount));
        lines.getColumns().add(Tables.column("Taxable", 70, l -> l.category() == PayLineCategory.EARNING
                ? (l.taxable() ? "Yes" : "No") : ""));
        lines.getItems().setAll(d.lines());
        lines.setPrefHeight(330);

        FlowPane totals = new FlowPane(24, 8,
                PayrollText.figure("Gross pay", Format.money(d.grossPay())),
                PayrollText.figure("Taxable income", Format.money(d.taxableIncome())),
                PayrollText.figure("Contributions", Format.money(d.employeeContributions())),
                PayrollText.figure("Withholding tax", Format.money(d.withholdingTax())),
                PayrollText.figure("Other deductions", Format.money(d.otherDeductions())),
                PayrollText.figure("Net pay", Format.money(d.netPay())));
        totals.getStyleClass().add("totals-bar");

        VBox body = new VBox(12, rate, lines, totals);
        if (!d.warnings().isEmpty()) {
            Label notes = new Label("To check:\n" + String.join("\n", d.warnings()));
            notes.getStyleClass().add("warning-list");
            notes.setWrapText(true);
            body.getChildren().add(notes);
        }
        Label attendance = new Label(Format.days(d.daysWorked()) + " days worked, " + Format.days(d.daysAbsent())
                + " absent, " + hours(d.lateUndertimeMinutes()) + " late or undertime, "
                + hours(d.overtimeMinutes()) + " approved overtime, " + Format.days(d.paidLeaveDays())
                + " paid and " + Format.days(d.unpaidLeaveDays()) + " unpaid leave days.");
        attendance.getStyleClass().add("hint");
        attendance.setWrapText(true);
        body.getChildren().add(attendance);
        body.setPrefWidth(720);
        body.setPadding(new javafx.geometry.Insets(12, 16, 8, 16));
        getDialogPane().setContent(body);
    }

    private static String hours(int minutes) {
        return minutes == 0 ? "0:00" : Format.minutes(minutes);
    }

    private static String kind(PayLineResponse l) {
        return switch (l.category()) {
            case EARNING -> l.amount().signum() < 0 ? "Less" : "Earning";
            case CONTRIBUTION -> "Contribution";
            case TAX -> "Tax";
            case DEDUCTION -> "Deduction";
            case EMPLOYER -> "Employer share";
        };
    }
}

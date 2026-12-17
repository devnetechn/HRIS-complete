package com.company.hris.desktop.views.payroll;

import java.math.BigDecimal;

import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.util.Format;

/** Payroll wording shared by the payroll screens. */
final class PayrollText {

    private PayrollText() {
    }

    static String contribution(ContributionType type) {
        return switch (type) {
            case SSS -> "SSS";
            case PHILHEALTH -> "PhilHealth";
            case PAGIBIG -> "Pag-IBIG";
        };
    }

    static String frequency(PayFrequency frequency) {
        return switch (frequency) {
            case WEEKLY -> "Weekly";
            case SEMI_MONTHLY -> "Semi-monthly";
            case MONTHLY -> "Monthly";
        };
    }

    static String portion(ContributionPortion portion) {
        return switch (portion) {
            case NONE -> "No contributions";
            case HALF -> "Half of the month's contributions";
            case REMAINDER -> "Rest of the month's contributions";
        };
    }

    static String period(PayrollRunResponse run) {
        return Format.dateRange(run.startDate(), run.endDate());
    }

    /** A right-aligned money column. */
    static <T> TableColumn<T, String> amount(String title, double width, java.util.function.Function<T, BigDecimal> value) {
        TableColumn<T, String> column = Tables.column(title, width, row -> Format.money(value.apply(row)));
        column.getStyleClass().add("amount-cell");
        return column;
    }

    static VBox figure(String label, String value) {
        Label caption = new Label(label);
        caption.getStyleClass().add("total-label");
        Label text = new Label(value);
        text.getStyleClass().add("total-value");
        return new VBox(2, caption, text);
    }

    static String percent(BigDecimal rate) {
        return rate == null ? "" : rate.movePointRight(2).stripTrailingZeros().toPlainString() + "%";
    }
}

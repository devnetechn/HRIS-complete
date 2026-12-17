package com.company.hris.desktop.views.employee;

import java.util.UUID;

import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;

/** Search for and pick one employee: active ones only (supervisors) or any status. */
public class EmployeePickerDialog extends Dialog<EmployeeSummaryResponse> {

    private final EmployeeService service;
    private final UUID exclude;
    private final TextField search = new TextField();
    private final ListView<EmployeeSummaryResponse> results = new ListView<>();
    private final Label status = new Label("Type a name or employee number, then press Enter.");
    private final boolean activeOnly;

    EmployeePickerDialog(Window owner, EmployeeService service, UUID exclude) {
        this(owner, service, exclude, "Select supervisor", true);
    }

    public EmployeePickerDialog(Window owner, EmployeeService service, UUID exclude, String title,
                                boolean activeOnly) {
        this.service = service;
        this.exclude = exclude;
        this.activeOnly = activeOnly;
        initOwner(owner);
        setTitle(title);
        setHeaderText(title);
        if (owner != null && owner.getScene() != null) {
            getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        ButtonType select = new ButtonType("Select", ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(select, ButtonType.CANCEL);
        getDialogPane().lookupButton(select).disableProperty()
                .bind(results.getSelectionModel().selectedItemProperty().isNull());

        search.setPromptText(activeOnly ? "Search active employees" : "Search employees");
        search.setOnAction(event -> runSearch());
        status.getStyleClass().add("hint");
        results.setPrefSize(520, 320);
        results.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(EmployeeSummaryResponse item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null
                        : item.fullName() + "   " + item.employeeNumber() + "   " + item.positionTitle()
                          + ", " + item.departmentName());
            }
        });
        results.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && results.getSelectionModel().getSelectedItem() != null) {
                setResult(results.getSelectionModel().getSelectedItem());
                close();
            }
        });
        getDialogPane().setContent(new VBox(10, search, status, results));
        setResultConverter(button -> button == select ? results.getSelectionModel().getSelectedItem() : null);
        setOnShown(event -> search.requestFocus());
    }

    private void runSearch() {
        String query = search.getText();
        status.setText("Searching...");
        FxAsync.run(() -> service.search(query, null, activeOnly ? EmploymentStatus.ACTIVE : null, 0, 50), page -> {
            results.getItems().setAll(page.items().stream().filter(e -> !e.id().equals(exclude)).toList());
            status.setText(results.getItems().isEmpty() ? activeOnly ? "No active employees match." : "No employees match." :
                    page.totalItems() > page.items().size() ? "Showing the first 50 matches. Refine the search."
                            : "Double-click a name or press Select.");
        }, error -> status.setText(ErrorMessages.describe(error)));
    }
}

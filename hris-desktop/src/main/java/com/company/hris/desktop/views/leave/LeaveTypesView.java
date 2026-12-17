package com.company.hris.desktop.views.leave;

import java.util.UUID;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.leave.LeaveCountBasis;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** The company's leave types. */
public class LeaveTypesView implements View {

    private final LeaveService service;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final TableView<LeaveTypeResponse> table = Tables.table("No leave types yet",
            "Create the leave types the company grants, such as vacation, sick and service incentive leave.");
    private final LoadingPane loading = new LoadingPane(table);
    private final Button edit = new Button("Edit");

    public LeaveTypesView(LeaveService service, boolean canManage) {
        this.service = service;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        table.getColumns().add(Tables.column("Code", 90, LeaveTypeResponse::code));
        table.getColumns().add(Tables.column("Name", 220, LeaveTypeResponse::name));
        table.getColumns().add(Tables.column("Pay", 70, t -> t.paid() ? "Paid" : "Unpaid"));
        table.getColumns().add(Tables.column("Credits", 110, t -> t.tracksBalance() ? "Yearly balance" : "No limit"));
        table.getColumns().add(Tables.column("Counts", 130,
                t -> t.countBasis() == LeaveCountBasis.WORK_DAYS ? "Work days" : "Calendar days"));
        table.getColumns().add(Tables.column("Half day", 80, t -> t.allowHalfDay() ? "Allowed" : "No"));
        table.getColumns().add(Tables.column("Status", 80, t -> t.active() ? "Active" : "Inactive"));

        Label title = new Label("Leave types");
        title.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, title, spacer);
        header.getStyleClass().add("toolbar");
        if (canManage) {
            Button create = new Button("New leave type");
            create.getStyleClass().add("button-primary");
            create.setOnAction(event -> edit(null));
            edit.getStyleClass().add("button-secondary");
            edit.setOnAction(event -> edit(table.getSelectionModel().getSelectedItem()));
            edit.setDisable(true);
            table.getSelectionModel().selectedItemProperty().addListener((obs, old, t) -> edit.setDisable(t == null));
            Tables.onOpen(table, this::edit);
            header.getChildren().addAll(create, edit);
        }
        Label hint = new Label("Statutory leave in the Philippines includes the service incentive leave (5 days a "
                + "year after one year of service), maternity, paternity, solo parent, VAWC and special leave for "
                + "women. Set up the types and credits your company grants; none are created automatically.");
        hint.getStyleClass().add("hint");
        hint.setWrapText(true);
        VBox panel = new VBox(10, header, hint, loading);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(loading, Priority.ALWAYS);
        VBox.setVgrow(panel, Priority.ALWAYS);
        root.getChildren().addAll(notification, panel);
    }

    private void load(UUID reselect) {
        loading.setLoading(true);
        FxAsync.run(service::types, list -> {
            loading.setLoading(false);
            table.getItems().setAll(list);
            list.stream().filter(t -> t.id().equals(reselect)).findFirst()
                    .ifPresent(t -> table.getSelectionModel().select(t));
        }, error -> {
            loading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void edit(LeaveTypeResponse existing) {
        new LeaveTypeDialog(root.getScene().getWindow(), service, existing).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Leave type " + saved.code() + " saved.");
            load(saved.id());
        });
    }

    @Override
    public String title() {
        return "Leave Types";
    }

    @Override
    public String description() {
        return "The kinds of leave the company grants and how they are counted";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        LeaveTypeResponse selected = table.getSelectionModel().getSelectedItem();
        load(selected == null ? null : selected.id());
    }
}

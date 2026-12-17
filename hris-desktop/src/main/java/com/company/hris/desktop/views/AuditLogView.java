package com.company.hris.desktop.views;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.common.AuditLogEntryResponse;
import com.company.hris.contracts.common.PageResponse;
import com.company.hris.desktop.components.EmptyState;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.PaginationBar;
import com.company.hris.desktop.services.AuditLogService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.FxAsync;

public class AuditLogView implements View {

    private static final int PAGE_SIZE = 50;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Manila"));

    private final AuditLogService service;
    private final VBox root = new VBox(12);
    private final TableView<AuditLogEntryResponse> table = new TableView<>();
    private final TextField actionFilter = new TextField();
    private final TextField actorFilter = new TextField();
    private final NotificationBar notification = new NotificationBar();
    private final LoadingPane loading;
    private final PaginationBar pagination;
    private int currentPage;

    public AuditLogView(AuditLogService service) {
        this.service = service;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        actionFilter.setPromptText("Action, e.g. AUTH_LOGIN");
        actorFilter.setPromptText("Username");
        Button apply = new Button("Apply filters");
        apply.getStyleClass().add("button-primary");
        apply.setOnAction(event -> load(0));
        actionFilter.setOnAction(event -> load(0));
        actorFilter.setOnAction(event -> load(0));
        Button clear = new Button("Clear");
        clear.getStyleClass().add("button-secondary");
        clear.setOnAction(event -> {
            actionFilter.clear();
            actorFilter.clear();
            load(0);
        });
        HBox filters = new HBox(8, actionFilter, actorFilter, apply, clear);
        filters.setAlignment(Pos.CENTER_LEFT);
        filters.getStyleClass().add("filter-bar");

        table.getColumns().add(column("Time (PHT)", 160, entry -> TIME_FORMAT.format(entry.occurredAt())));
        table.getColumns().add(column("User", 140, AuditLogEntryResponse::actorUsername));
        table.getColumns().add(column("Action", 200, AuditLogEntryResponse::action));
        table.getColumns().add(column("Outcome", 90, AuditLogEntryResponse::outcome));
        table.getColumns().add(column("Record", 220, entry -> entry.entityType() == null
                ? "" : entry.entityType() + " " + entry.entityId()));
        table.getColumns().add(column("IP address", 120, AuditLogEntryResponse::ipAddress));
        table.getColumns().add(column("Details", 260, AuditLogEntryResponse::detailsJson));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new EmptyState("No audit entries", "No entries match the current filters."));

        loading = new LoadingPane(table);
        VBox.setVgrow(loading, Priority.ALWAYS);
        pagination = new PaginationBar(this::load);

        root.getChildren().addAll(notification, filters, loading, pagination);
    }

    private static TableColumn<AuditLogEntryResponse, String> column(
            String title, double width, java.util.function.Function<AuditLogEntryResponse, String> value) {
        TableColumn<AuditLogEntryResponse, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }

    private void load(int page) {
        loading.setLoading(true);
        String action = actionFilter.getText();
        String actor = actorFilter.getText();
        FxAsync.run(() -> service.search(action, actor, page, PAGE_SIZE),
                this::showPage,
                error -> {
                    loading.setLoading(false);
                    notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
                });
    }

    private void showPage(PageResponse<AuditLogEntryResponse> result) {
        loading.setLoading(false);
        notification.hide();
        currentPage = result.page();
        table.getItems().setAll(result.items());
        pagination.update(result.page(), result.size(), result.totalItems(), result.totalPages());
    }

    @Override
    public String title() {
        return "Audit Log";
    }

    @Override
    public String description() {
        return "Security and data-change events recorded by the server";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        load(currentPage);
    }
}

package com.company.hris.desktop.views.admin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.contracts.admin.PermissionResponse;
import com.company.hris.contracts.admin.RolePermissionsRequest;
import com.company.hris.contracts.admin.RoleResponse;
import com.company.hris.contracts.admin.TemporaryPasswordResponse;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.UserAdminService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/**
 * User accounts and what each role may do. Buttons follow the signed-in user's permissions; the
 * server enforces the same rules, including that nobody can grant or take over more access than they have.
 */
public class UsersRolesView implements View {

    private final UserAdminService service;
    private final EmployeeService employees;
    private final CurrentUserResponse me;
    private final boolean managesUsers;
    private final boolean managesRoles;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();

    private final TableView<UserResponse> users = Tables.table("No user accounts", "No accounts match the search.");
    private final LoadingPane usersLoading;
    private final TextField search = new TextField();
    private final Button create = new Button("New user");
    private final Button edit = new Button("Edit");
    private final Button roles = new Button("Roles");
    private final Button disable = new Button("Disable");
    private final Button enable = new Button("Enable");
    private final Button unlock = new Button("Unlock");
    private final Button reset = new Button("Reset password");
    private final Button signOut = new Button("Sign out everywhere");
    private List<UserResponse> allUsers = List.of();

    private final TableView<RoleResponse> roleTable = Tables.table("No roles", "");
    private final VBox permissionBox = new VBox(14);
    private final Label roleHeading = new Label();
    private final Label roleNote = new Label();
    private final Button savePermissions = new Button("Save permissions");
    private final Map<String, CheckBox> permissionBoxes = new LinkedHashMap<>();
    private List<RoleResponse> roleList = List.of();
    private List<PermissionResponse> permissions = List.of();

    public UsersRolesView(UserAdminService service, EmployeeService employees, CurrentUserResponse me) {
        this.service = service;
        this.employees = employees;
        this.me = me;
        this.managesUsers = me.hasPermission(PermissionCodes.USER_MANAGE);
        this.managesRoles = me.hasPermission(PermissionCodes.ROLE_MANAGE);
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));
        usersLoading = new LoadingPane(users);

        TabPane tabs = new TabPane(new Tab("Users", usersTab()), new Tab("Roles and permissions", rolesTab()));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        root.getChildren().addAll(notification, tabs);
    }

    // ------------------------------------------------------------------ users

    private Node usersTab() {
        search.setPromptText("Search username, name or role");
        search.setPrefColumnCount(24);
        search.textProperty().addListener((obs, old, text) -> filter());
        for (Button b : List.of(create, edit, roles, disable, enable, unlock, reset, signOut)) {
            b.getStyleClass().add("button-secondary");
        }
        create.getStyleClass().setAll("button", "button-primary");
        create.setOnAction(event -> createUser());
        edit.setOnAction(event -> selected().ifPresent(this::editUser));
        roles.setOnAction(event -> selected().ifPresent(this::editRoles));
        disable.setOnAction(event -> act(UserActionDialog.Kind.DISABLE));
        enable.setOnAction(event -> act(UserActionDialog.Kind.ENABLE));
        unlock.setOnAction(event -> act(UserActionDialog.Kind.UNLOCK));
        reset.setOnAction(event -> act(UserActionDialog.Kind.RESET_PASSWORD));
        signOut.setOnAction(event -> act(UserActionDialog.Kind.SIGN_OUT));
        create.setVisible(managesUsers);
        create.setManaged(managesUsers);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox toolbar = new HBox(8, search, spacer, create);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        HBox actions = new HBox(8, edit, roles, disable, enable, unlock, reset, signOut);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.setVisible(managesUsers || managesRoles);
        actions.setManaged(managesUsers || managesRoles);

        users.getColumns().add(Tables.column("Username", 140, UserResponse::username));
        users.getColumns().add(Tables.column("Name", 180, UserResponse::displayName));
        users.getColumns().add(Tables.column("Roles", 170, this::roleNames));
        users.getColumns().add(Tables.column("Status", 120, UsersRolesView::status));
        users.getColumns().add(Tables.column("Last sign-in", 150, u -> u.lastLoginAt() == null ? "Never"
                : Format.dateTime(u.lastLoginAt())));
        users.getColumns().add(Tables.column("Sessions", 70, u -> String.valueOf(u.activeSessions())));
        users.getColumns().add(Tables.column("Employee", 180, u -> u.employeeId() == null ? ""
                : u.employeeName() + "  " + u.employeeNumber()));
        users.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        users.getSelectionModel().selectedItemProperty().addListener((obs, old, user) -> updateButtons());
        Tables.onOpen(users, user -> {
            if (managesUsers) {
                editUser(user);
            }
        });
        updateButtons();

        VBox box = new VBox(10, toolbar, actions, usersLoading);
        box.getStyleClass().add("tab-content");
        VBox.setVgrow(usersLoading, Priority.ALWAYS);
        return box;
    }

    static String status(UserResponse u) {
        if (!u.active()) {
            return "Disabled";
        }
        if (u.locked()) {
            return "Locked";
        }
        return u.mustChangePassword() ? "Must change password" : "Active";
    }

    private Optional<UserResponse> selected() {
        return Optional.ofNullable(users.getSelectionModel().getSelectedItem());
    }

    private void updateButtons() {
        UserResponse user = users.getSelectionModel().getSelectedItem();
        boolean none = user == null;
        boolean self = user != null && user.id().equals(me.id());
        edit.setDisable(none || !managesUsers);
        roles.setDisable(none || !managesRoles);
        disable.setDisable(none || !managesUsers || self || !user.active());
        enable.setDisable(none || !managesUsers || user.active());
        unlock.setDisable(none || !managesUsers || !user.locked());
        reset.setDisable(none || !managesUsers || self);
        signOut.setDisable(none || !managesUsers || self || user.activeSessions() == 0);
    }

    private void filter() {
        String text = search.getText() == null ? "" : search.getText().trim().toLowerCase(java.util.Locale.ROOT);
        UserResponse keep = users.getSelectionModel().getSelectedItem();
        List<UserResponse> shown = allUsers.stream().filter(u -> text.isEmpty()
                || u.username().toLowerCase(java.util.Locale.ROOT).contains(text)
                || u.displayName().toLowerCase(java.util.Locale.ROOT).contains(text)
                || roleNames(u).toLowerCase(java.util.Locale.ROOT).contains(text)).toList();
        users.getItems().setAll(shown);
        if (keep != null) {
            shown.stream().filter(u -> u.id().equals(keep.id())).findFirst()
                    .ifPresent(u -> users.getSelectionModel().select(u));
        }
        updateButtons();
    }

    private void loadUsers() {
        usersLoading.setLoading(true);
        FxAsync.run(service::users, list -> {
            usersLoading.setLoading(false);
            allUsers = list;
            filter();
        }, this::fail);
    }

    private void createUser() {
        new UserDialog(window(), service, employees, roleList, null).showAndWait().ifPresent(result -> {
            TemporaryPasswordResponse created = (TemporaryPasswordResponse) result;
            notification.show(NotificationBar.Kind.SUCCESS, "Account " + created.user().username() + " created.");
            new TemporaryPasswordDialog(window(), created).showAndWait();
            reload();
        });
    }

    /** The roles' display names, as the server names them; the code if the roles are not loaded yet. */
    private String roleNames(UserResponse user) {
        return String.join(", ", user.roles().stream().map(code -> roleList.stream()
                .filter(r -> r.code().equals(code)).map(RoleResponse::name).findFirst()
                .orElse(Format.label(code))).toList());
    }

    private void editUser(UserResponse user) {
        new UserDialog(window(), service, employees, roleList, user).showAndWait().ifPresent(result -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Account " + user.username() + " saved.");
            reload();
        });
    }

    private void editRoles(UserResponse user) {
        new UserRolesDialog(window(), service, roleList, user).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Roles of " + user.username() + " changed to "
                    + roleNames(saved) + ".");
            reload();
        });
    }

    private void act(UserActionDialog.Kind kind) {
        selected().ifPresent(user -> new UserActionDialog(window(), service, user, kind).showAndWait()
                .ifPresent(result -> {
                    if (result instanceof TemporaryPasswordResponse reset) {
                        new TemporaryPasswordDialog(window(), reset).showAndWait();
                    }
                    notification.show(NotificationBar.Kind.SUCCESS, switch (kind) {
                        case DISABLE -> user.username() + " is disabled and signed out.";
                        case ENABLE -> user.username() + " can sign in again.";
                        case UNLOCK -> user.username() + " is unlocked.";
                        case RESET_PASSWORD -> "The password of " + user.username() + " was reset.";
                        case SIGN_OUT -> user.username() + " was signed out everywhere.";
                    });
                    reload();
                }));
    }

    // ------------------------------------------------------------------ roles

    private Node rolesTab() {
        roleTable.getColumns().add(Tables.column("Role", 150, RoleResponse::name));
        roleTable.getColumns().add(Tables.column("Users", 60, r -> String.valueOf(r.activeUsers())));
        roleTable.getColumns().add(Tables.column("Permissions", 90, r -> String.valueOf(r.permissions().size())));
        roleTable.setPrefWidth(320);
        roleTable.setMinWidth(300);
        roleTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        roleTable.getSelectionModel().selectedItemProperty().addListener((obs, old, role) -> showRole(role));

        roleHeading.getStyleClass().add("section-title");
        roleNote.getStyleClass().add("text-muted");
        roleNote.setWrapText(true);
        savePermissions.getStyleClass().add("button-primary");
        savePermissions.setOnAction(event -> savePermissions());
        savePermissions.setVisible(managesRoles);
        savePermissions.setManaged(managesRoles);

        ScrollPane scroll = new ScrollPane(permissionBox);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("form-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox detail = new VBox(10, roleHeading, roleNote, scroll, savePermissions);
        detail.getStyleClass().add("panel");
        HBox.setHgrow(detail, Priority.ALWAYS);
        HBox box = new HBox(16, roleTable, detail);
        box.getStyleClass().add("tab-content");
        return box;
    }

    private void loadRoles() {
        FxAsync.run(() -> new Object[] {service.roles(), service.permissions()}, result -> {
            @SuppressWarnings("unchecked")
            List<RoleResponse> loadedRoles = (List<RoleResponse>) result[0];
            @SuppressWarnings("unchecked")
            List<PermissionResponse> loadedPermissions = (List<PermissionResponse>) result[1];
            String keep = roleTable.getSelectionModel().getSelectedItem() == null ? null
                    : roleTable.getSelectionModel().getSelectedItem().code();
            roleList = loadedRoles;
            permissions = loadedPermissions;
            users.refresh();
            buildPermissionBoxes();
            roleTable.getItems().setAll(loadedRoles);
            RoleResponse select = loadedRoles.stream().filter(r -> r.code().equals(keep)).findFirst()
                    .orElse(loadedRoles.isEmpty() ? null : loadedRoles.getFirst());
            if (select != null) {
                roleTable.getSelectionModel().select(select);
                showRole(select);
            }
        }, this::fail);
    }

    private void buildPermissionBoxes() {
        permissionBox.getChildren().clear();
        permissionBoxes.clear();
        Map<String, List<PermissionResponse>> byModule = new LinkedHashMap<>();
        for (PermissionResponse p : permissions) {
            byModule.computeIfAbsent(p.module(), k -> new ArrayList<>()).add(p);
        }
        for (Map.Entry<String, List<PermissionResponse>> module : byModule.entrySet()) {
            Label heading = new Label(Format.label(module.getKey()));
            heading.getStyleClass().add("report-group");
            VBox group = new VBox(6, heading);
            for (PermissionResponse p : module.getValue()) {
                CheckBox box = new CheckBox(p.description());
                box.setUserData(p.code());
                box.setWrapText(true);
                permissionBoxes.put(p.code(), box);
                group.getChildren().add(box);
            }
            permissionBox.getChildren().add(group);
        }
    }

    private void showRole(RoleResponse role) {
        if (role == null) {
            permissionBox.setDisable(true);
            return;
        }
        roleHeading.setText(role.name() + "   " + role.activeUsers() + " active user(s)");
        roleNote.setText(!role.editable() ? role.description() + ". The administrator role always has every "
                + "permission." : role.description() + ". Changes apply to everyone with this role at once.");
        permissionBoxes.forEach((code, box) -> box.setSelected(role.permissions().contains(code)));
        boolean editable = managesRoles && role.editable();
        permissionBox.setDisable(!editable);
        savePermissions.setDisable(!editable);
    }

    private void savePermissions() {
        RoleResponse role = roleTable.getSelectionModel().getSelectedItem();
        if (role == null) {
            return;
        }
        List<String> chosen = new ArrayList<>(new TreeSet<>(permissionBoxes.entrySet().stream()
                .filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey).toList()));
        savePermissions.setDisable(true);
        FxAsync.run(() -> service.setPermissions(role.code(), new RolePermissionsRequest(chosen)), saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Permissions of " + saved.name() + " saved.");
            loadRoles();
        }, error -> {
            savePermissions.setDisable(false);
            fail(error);
        });
    }

    // ------------------------------------------------------------------ common

    private void reload() {
        loadUsers();
        loadRoles();
    }

    private void fail(Throwable error) {
        usersLoading.setLoading(false);
        notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
    }

    private Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Users & Roles";
    }

    @Override
    public String description() {
        return "User accounts, sign-in access and role permissions";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        reload();
    }
}

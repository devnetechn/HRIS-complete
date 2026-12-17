package com.company.hris.desktop.views.admin;

import java.util.ArrayList;
import java.util.List;

import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import com.company.hris.contracts.admin.RoleResponse;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.contracts.admin.UserRolesRequest;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.services.UserAdminService;
import com.company.hris.desktop.util.FxAsync;

/** Changes an account's roles. The change applies to the user's next request. */
class UserRolesDialog extends FormDialog<UserResponse> {

    private final UserAdminService service;
    private final UserResponse user;
    private final List<CheckBox> boxes = new ArrayList<>();

    UserRolesDialog(Window owner, UserAdminService service, List<RoleResponse> roles, UserResponse user) {
        super(owner, "Roles of " + user.username(), "Save roles");
        this.service = service;
        this.user = user;
        VBox list = new VBox(10);
        for (RoleResponse role : roles) {
            CheckBox box = new CheckBox(role.name());
            box.setUserData(role.code());
            box.setSelected(user.roles().contains(role.code()));
            Label description = new Label(role.description());
            description.getStyleClass().add("hint");
            description.setWrapText(true);
            boxes.add(box);
            list.getChildren().add(new VBox(2, box, description));
        }
        Label hint = new Label("The user's access changes at once; they do not need to sign in again.");
        hint.getStyleClass().add("hint");
        list.getChildren().add(hint);
        setForm(list, false);
    }

    @Override
    protected FxAsync.Work<UserResponse> submit() {
        List<String> roles = boxes.stream().filter(CheckBox::isSelected).map(b -> (String) b.getUserData()).toList();
        if (roles.isEmpty()) {
            throw new IllegalArgumentException("Choose at least one role. To stop access, disable the account.");
        }
        UserRolesRequest request = new UserRolesRequest(roles, user.version());
        return () -> service.setRoles(user.id(), request);
    }
}

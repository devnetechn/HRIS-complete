package com.company.hris.desktop.views.admin;

import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import com.company.hris.contracts.admin.TemporaryPasswordResponse;
import com.company.hris.contracts.admin.UserActionRequest;
import com.company.hris.contracts.admin.UserResponse;
import com.company.hris.desktop.components.FormDialog;
import com.company.hris.desktop.components.Forms;
import com.company.hris.desktop.services.UserAdminService;
import com.company.hris.desktop.util.FxAsync;

/** Disable, enable, unlock, reset password or sign out everywhere, with an optional reason for the audit log. */
class UserActionDialog extends FormDialog<Object> {

    enum Kind {
        DISABLE("Disable account", "Disable",
                "The user is signed out at once and cannot sign in until the account is enabled again."),
        ENABLE("Enable account", "Enable", "The user can sign in again with their current password."),
        UNLOCK("Unlock account", "Unlock",
                "Clears the lock from repeated wrong passwords, so the user can try again now."),
        RESET_PASSWORD("Reset password", "Reset password",
                "Creates a new temporary password and signs the user out everywhere. They must change it "
                        + "when they next sign in."),
        SIGN_OUT("Sign out everywhere", "Sign out",
                "Ends every session of this user, for example after a lost laptop. Their password stays the same.");

        final String title;
        final String button;
        final String explanation;

        Kind(String title, String button, String explanation) {
            this.title = title;
            this.button = button;
            this.explanation = explanation;
        }
    }

    private final UserAdminService service;
    private final UserResponse user;
    private final Kind kind;
    private final TextArea reason = Forms.area("Optional: recorded in the audit log");

    UserActionDialog(Window owner, UserAdminService service, UserResponse user, Kind kind) {
        super(owner, kind.title + ": " + user.username(), kind.button);
        this.service = service;
        this.user = user;
        this.kind = kind;
        GridPane grid = Forms.grid();
        Label explanation = new Label(kind.explanation);
        explanation.setWrapText(true);
        Forms.wide(grid, 0, "Account", Forms.value(user.displayName() + " (" + user.username() + ")"));
        Forms.wide(grid, 1, "", explanation);
        Forms.wide(grid, 2, "Reason", reason);
        reason.setPrefRowCount(3);
        setForm(grid, false);
    }

    @Override
    protected FxAsync.Work<Object> submit() {
        UserActionRequest request = new UserActionRequest(Forms.read(reason), user.version());
        return switch (kind) {
            case DISABLE -> () -> service.act(user.id(), UserAdminService.Action.DISABLE, request);
            case ENABLE -> () -> service.act(user.id(), UserAdminService.Action.ENABLE, request);
            case UNLOCK -> () -> service.act(user.id(), UserAdminService.Action.UNLOCK, request);
            case SIGN_OUT -> () -> service.act(user.id(), UserAdminService.Action.SIGN_OUT, request);
            case RESET_PASSWORD -> () -> {
                TemporaryPasswordResponse response = service.resetPassword(user.id(), request);
                return response;
            };
        };
    }
}

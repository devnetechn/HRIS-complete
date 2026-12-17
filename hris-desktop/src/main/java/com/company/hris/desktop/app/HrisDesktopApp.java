package com.company.hris.desktop.app;

import java.io.IOException;
import java.util.Objects;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.desktop.api.ApiClient;
import com.company.hris.desktop.auth.SessionManager;
import com.company.hris.desktop.components.Dialogs;
import com.company.hris.desktop.config.ClientConfig;
import com.company.hris.desktop.controllers.LoginController;
import com.company.hris.desktop.services.AuditLogService;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.services.LeaveService;
import com.company.hris.desktop.services.PayrollService;
import com.company.hris.desktop.services.ReportService;
import com.company.hris.desktop.services.UserAdminService;
import com.company.hris.desktop.services.EmployeeService;
import com.company.hris.desktop.services.OrganizationService;
import com.company.hris.desktop.services.AuthService;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.ChangePasswordDialog;
import com.company.hris.desktop.views.MainShell;

public class HrisDesktopApp extends Application {

    private static final Logger log = LoggerFactory.getLogger(HrisDesktopApp.class);
    private static final String STYLESHEET = "/css/hris.css";

    private Stage stage;
    private ClientConfig config;
    private AppEdition edition;
    private SessionManager session;
    private AuthService authService;
    private AuditLogService auditLogService;
    private EmployeeService employeeService;
    private OrganizationService organizationService;
    private AttendanceService attendanceService;
    private LeaveService leaveService;
    private PayrollService payrollService;
    private ReportService reportService;
    private UserAdminService userAdminService;
    private String serverDescription;

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        try {
            edition = AppEdition.fromProperty(System.getProperty(AppEdition.PROPERTY));
            config = ClientConfig.load();
        } catch (RuntimeException e) {
            log.error("Invalid client configuration", e);
            Dialogs.error(null, "Configuration error", e.getMessage());
            Platform.exit();
            return;
        }
        session = new SessionManager();
        ApiClient api = new ApiClient(config, session::accessToken);
        api.onUnauthenticated(() -> FxAsync.onFxThread(() -> {
            if (session.isSignedIn()) {
                session.clear();
                showLogin("Your session has ended. Please sign in again.");
            }
        }));
        authService = new AuthService(api, session);
        auditLogService = new AuditLogService(api);
        employeeService = new EmployeeService(api);
        organizationService = new OrganizationService(api);
        attendanceService = new AttendanceService(api);
        leaveService = new LeaveService(api);
        payrollService = new PayrollService(api);
        reportService = new ReportService(api);
        userAdminService = new UserAdminService(api);
        serverDescription = config.serverUri() + (config.isSecure() ? "" : "  (unencrypted connection)");

        stage.setTitle(edition.displayName());
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        showLogin(null);
        stage.show();
    }

    private void showLogin(String message) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/login.fxml"));
            Parent root = loader.load();
            LoginController controller = loader.getController();
            controller.init(authService, edition.displayName(), "Server: " + serverDescription, this::onSignedIn);
            if (message != null) {
                controller.showMessage(message);
            }
            setScene(root);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load login view", e);
        }
    }

    private void onSignedIn(CurrentUserResponse user) {
        if (!edition.allows(user.roles())) {
            log.info("Account {} refused: no role for {}", user.username(), edition.displayName());
            FxAsync.run(() -> {
                authService.logout();
                return Boolean.TRUE;
            }, ok -> showLogin(edition.refusal()), error -> showLogin(edition.refusal()));
            return;
        }
        if (user.passwordChangeRequired()) {
            setScene(new javafx.scene.layout.StackPane());
            boolean changed = new ChangePasswordDialog(stage, authService, true).showAndWait().orElse(false);
            if (!changed) {
                endSession();
                return;
            }
        }
        CurrentUserResponse current = session.currentUser().orElse(user);
        setScene(new MainShell(edition, current, serverDescription, auditLogService, employeeService, organizationService,
                attendanceService, leaveService, payrollService, reportService, userAdminService,
                this::changePassword,
                this::confirmSignOut));
    }

    private void changePassword() {
        new ChangePasswordDialog(stage, authService, false).showAndWait();
    }

    private void confirmSignOut() {
        if (Dialogs.confirm(stage, "Sign out", "Sign out of HRIS on this workstation?", "Sign out")) {
            endSession();
        }
    }

    private void endSession() {
        FxAsync.run(() -> {
            authService.logout();
            return Boolean.TRUE;
        }, ok -> showLogin(null), error -> showLogin(null));
    }

    private void setScene(Parent root) {
        Scene scene = stage.getScene();
        if (scene == null) {
            scene = new Scene(root, 1280, 800);
            scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource(STYLESHEET)).toExternalForm());
            stage.setScene(scene);
        } else {
            scene.setRoot(root);
        }
    }

    @Override
    public void stop() {
        if (session != null && session.isSignedIn()) {
            authService.logout();
        }
        FxAsync.shutdown();
    }
}

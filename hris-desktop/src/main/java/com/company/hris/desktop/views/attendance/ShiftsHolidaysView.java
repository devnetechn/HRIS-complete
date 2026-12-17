package com.company.hris.desktop.views.attendance;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.stream.IntStream;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import com.company.hris.contracts.attendance.HolidayResponse;
import com.company.hris.contracts.attendance.ShiftResponse;
import com.company.hris.desktop.components.Dialogs;
import com.company.hris.desktop.components.LoadingPane;
import com.company.hris.desktop.components.NotificationBar;
import com.company.hris.desktop.components.Tables;
import com.company.hris.desktop.services.AttendanceService;
import com.company.hris.desktop.util.ErrorMessages;
import com.company.hris.desktop.util.Format;
import com.company.hris.desktop.util.FxAsync;
import com.company.hris.desktop.views.View;

/** Shift templates and the holiday calendar. */
public class ShiftsHolidaysView implements View {

    private final AttendanceService service;
    private final boolean canManage;
    private final VBox root = new VBox(12);
    private final NotificationBar notification = new NotificationBar();
    private final TableView<ShiftResponse> shifts =
            Tables.table("No shifts yet", "Create the company's shifts, then assign them to employees.");
    private final TableView<HolidayResponse> holidays =
            Tables.table("No holidays for this year", "Add the holidays declared for the year.");
    private final LoadingPane shiftsLoading = new LoadingPane(shifts);
    private final LoadingPane holidaysLoading = new LoadingPane(holidays);
    private final ComboBox<Integer> year = new ComboBox<>();
    private final Button editShift = new Button("Edit");
    private final Button editHoliday = new Button("Edit");
    private final Button deleteHoliday = new Button("Delete");

    public ShiftsHolidaysView(AttendanceService service, boolean canManage) {
        this.service = service;
        this.canManage = canManage;
        root.getStyleClass().add("content-page");
        root.setPadding(new Insets(24));

        shifts.getColumns().add(Tables.column("Code", 100, ShiftResponse::code));
        shifts.getColumns().add(Tables.column("Hours", 160, s -> Format.time(s.startTime()) + " - "
                + Format.time(s.endTime()) + (s.overnight() ? " +1" : "")));
        shifts.getColumns().add(Tables.column("Break", 130, s -> s.breakStart() == null ? "None"
                : s.breakMinutes() + " min, " + Format.time(s.breakStart())));
        shifts.getColumns().add(Tables.column("Paid", 55, s -> Format.minutes(s.scheduledMinutes())));
        shifts.getColumns().add(Tables.column("Grace", 60, s -> s.graceMinutes() + " min"));
        shifts.getColumns().add(Tables.column("Status", 70, s -> s.active() ? "Active" : "Inactive"));

        holidays.getColumns().add(Tables.column("Date", 100, h -> Format.day(h.date())));
        holidays.getColumns().add(Tables.column("Name", 200, HolidayResponse::name));
        holidays.getColumns().add(Tables.column("Type", 140, h -> Format.label(h.type())));

        int currentYear = LocalDate.now(ZoneId.of("Asia/Manila")).getYear();
        year.getItems().setAll(IntStream.rangeClosed(currentYear - 3, currentYear + 1).boxed().toList());
        year.setValue(currentYear);
        year.valueProperty().addListener((obs, old, value) -> loadHolidays(null));

        Button newShift = new Button("New shift");
        newShift.getStyleClass().add("button-primary");
        newShift.setOnAction(event -> editShift(null));
        editShift.getStyleClass().add("button-secondary");
        editShift.setOnAction(event -> editShift(shifts.getSelectionModel().getSelectedItem()));
        Button newHoliday = new Button("New holiday");
        newHoliday.getStyleClass().add("button-primary");
        newHoliday.setOnAction(event -> editHoliday(null));
        editHoliday.getStyleClass().add("button-secondary");
        editHoliday.setOnAction(event -> editHoliday(holidays.getSelectionModel().getSelectedItem()));
        deleteHoliday.getStyleClass().add("button-secondary");
        deleteHoliday.setOnAction(event -> deleteHoliday(holidays.getSelectionModel().getSelectedItem()));

        shifts.getSelectionModel().selectedItemProperty().addListener((obs, old, s) -> updateButtons());
        holidays.getSelectionModel().selectedItemProperty().addListener((obs, old, h) -> updateButtons());
        if (canManage) {
            Tables.onOpen(shifts, this::editShift);
            Tables.onOpen(holidays, this::editHoliday);
        }

        VBox shiftPanel = panel(new Label("Shifts"), shiftsLoading, new Node[0], newShift, editShift);
        VBox holidayPanel = panel(new Label("Holidays"), holidaysLoading, new Node[] {year},
                newHoliday, editHoliday, deleteHoliday);
        HBox panels = new HBox(shiftPanel, holidayPanel);
        panels.getStyleClass().add("split-panels");
        HBox.setHgrow(shiftPanel, Priority.ALWAYS);
        HBox.setHgrow(holidayPanel, Priority.ALWAYS);
        shiftPanel.setPrefWidth(700);
        holidayPanel.setPrefWidth(460);
        holidayPanel.setMinWidth(460);
        VBox.setVgrow(panels, Priority.ALWAYS);
        root.getChildren().addAll(notification, panels);
        updateButtons();
    }

    private VBox panel(Label title, Node table, Node[] always, Button... actions) {
        title.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, title, spacer);
        header.getStyleClass().add("toolbar");
        header.getChildren().addAll(always);
        if (canManage) {
            header.getChildren().addAll(actions);
        }
        title.setMinWidth(Region.USE_PREF_SIZE);
        header.getChildren().forEach(node -> {
            if (node instanceof Region region && node != spacer) {
                region.setMinWidth(Region.USE_PREF_SIZE);
            }
        });
        VBox panel = new VBox(10, header, table);
        panel.getStyleClass().add("panel");
        VBox.setVgrow(table, Priority.ALWAYS);
        return panel;
    }

    private void updateButtons() {
        editShift.setDisable(shifts.getSelectionModel().getSelectedItem() == null);
        boolean noHoliday = holidays.getSelectionModel().getSelectedItem() == null;
        editHoliday.setDisable(noHoliday);
        deleteHoliday.setDisable(noHoliday);
    }

    private void loadShifts(UUID reselect) {
        shiftsLoading.setLoading(true);
        FxAsync.run(service::shifts, list -> {
            shiftsLoading.setLoading(false);
            shifts.getItems().setAll(list);
            list.stream().filter(s -> s.id().equals(reselect)).findFirst()
                    .ifPresent(s -> shifts.getSelectionModel().select(s));
        }, error -> {
            shiftsLoading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void loadHolidays(UUID reselect) {
        Integer selectedYear = year.getValue();
        if (selectedYear == null) {
            return;
        }
        holidaysLoading.setLoading(true);
        FxAsync.run(() -> service.holidays(selectedYear), list -> {
            holidaysLoading.setLoading(false);
            holidays.getItems().setAll(list);
            list.stream().filter(h -> h.id().equals(reselect)).findFirst()
                    .ifPresent(h -> holidays.getSelectionModel().select(h));
        }, error -> {
            holidaysLoading.setLoading(false);
            notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error));
        });
    }

    private void editShift(ShiftResponse existing) {
        new ShiftDialog(window(), service, existing).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, "Shift " + saved.code() + " saved.");
            loadShifts(saved.id());
        });
    }

    private void editHoliday(HolidayResponse existing) {
        new HolidayDialog(window(), service, existing).showAndWait().ifPresent(saved -> {
            notification.show(NotificationBar.Kind.SUCCESS, saved.name() + " saved.");
            if (!Integer.valueOf(saved.date().getYear()).equals(year.getValue())) {
                year.setValue(saved.date().getYear());
            }
            loadHolidays(saved.id());
        });
    }

    private void deleteHoliday(HolidayResponse holiday) {
        if (holiday == null || !Dialogs.confirm(window(), "Delete holiday",
                "Delete " + holiday.name() + " on " + Format.date(holiday.date()) + "? Time records for that date "
                        + "will treat it as an ordinary day.", "Delete")) {
            return;
        }
        FxAsync.run(() -> {
            service.deleteHoliday(holiday.id());
            return null;
        }, done -> {
            notification.show(NotificationBar.Kind.SUCCESS, holiday.name() + " deleted.");
            loadHolidays(null);
        }, error -> notification.show(NotificationBar.Kind.ERROR, ErrorMessages.describe(error)));
    }

    private javafx.stage.Window window() {
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    @Override
    public String title() {
        return "Shifts & Holidays";
    }

    @Override
    public String description() {
        return "Work hours and the holiday calendar used by time records";
    }

    @Override
    public Node root() {
        return root;
    }

    @Override
    public void onShow() {
        ShiftResponse shift = shifts.getSelectionModel().getSelectedItem();
        HolidayResponse holiday = holidays.getSelectionModel().getSelectedItem();
        loadShifts(shift == null ? null : shift.id());
        loadHolidays(holiday == null ? null : holiday.id());
    }
}

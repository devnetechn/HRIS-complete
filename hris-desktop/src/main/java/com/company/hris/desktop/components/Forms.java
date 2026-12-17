package com.company.hris.desktop.components;

import java.util.List;
import java.util.function.Function;

import javafx.geometry.HPos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.util.StringConverter;

import com.company.hris.desktop.util.Format;

/** Small helpers for consistent two-column forms and read-only detail grids. */
public final class Forms {

    private Forms() {
    }

    /** Grid with two label/field pairs per row. */
    public static GridPane grid() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.getStyleClass().add("form-grid");
        for (int i = 0; i < 2; i++) {
            ColumnConstraints label = new ColumnConstraints();
            label.setMinWidth(130);
            label.setHalignment(HPos.LEFT);
            ColumnConstraints field = new ColumnConstraints();
            field.setHgrow(Priority.ALWAYS);
            field.setMinWidth(150);
            grid.getColumnConstraints().addAll(label, field);
        }
        return grid;
    }

    /** One label/field pair in the left (column 0) or right (column 1) half. */
    public static void add(GridPane grid, int row, int half, String label, Node field) {
        grid.add(fieldLabel(label), half * 2, row);
        grid.add(field, half * 2 + 1, row);
        if (field instanceof javafx.scene.layout.Region region) {
            region.setMaxWidth(Double.MAX_VALUE);
        }
    }

    /** A field spanning the full width. */
    public static void wide(GridPane grid, int row, String label, Node field) {
        grid.add(fieldLabel(label), 0, row);
        grid.add(field, 1, row, 3, 1);
        if (field instanceof javafx.scene.layout.Region region) {
            region.setMaxWidth(Double.MAX_VALUE);
        }
    }

    public static Label fieldLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("field-label");
        label.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        return label;
    }

    public static Label section(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        return label;
    }

    /** Read-only value for detail views. */
    public static Label value(String text) {
        Label label = new Label(Format.orDash(text));
        label.getStyleClass().add("field-value");
        label.setWrapText(true);
        return label;
    }

    public static TextField text(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        return field;
    }

    public static TextArea area(String prompt) {
        TextArea area = new TextArea();
        area.setPromptText(prompt);
        area.setPrefRowCount(3);
        area.setWrapText(true);
        return area;
    }

    /** Trimmed text, or null when blank. */
    public static String read(TextInputControl control) {
        String value = control.getText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    public static <E extends Enum<E>> ComboBox<E> enumCombo(List<E> values) {
        return combo(values, Format::label);
    }

    public static <T> ComboBox<T> combo(List<T> values, Function<T, String> label) {
        ComboBox<T> combo = new ComboBox<>();
        combo.getItems().setAll(values);
        combo.setConverter(converter(label));
        combo.setMaxWidth(Double.MAX_VALUE);
        return combo;
    }

    /**
     * A combo box whose choices include null (for example "All statuses"). A plain ComboBox shows a
     * null value as blank, so both the list cells and the button cell use {@code label}, which must
     * accept null.
     */
    public static <T> ComboBox<T> nullableCombo(List<T> values, Function<T, String> label) {
        ComboBox<T> combo = new ComboBox<>();
        combo.getItems().setAll(values);
        combo.setConverter(converter(label));
        combo.setCellFactory(list -> new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : label.apply(item));
            }
        });
        combo.setButtonCell(new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(label.apply(item));
            }
        });
        return combo;
    }

    public static <T> StringConverter<T> converter(Function<T, String> label) {
        return new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : label.apply(value);
            }

            @Override
            public T fromString(String string) {
                return null;
            }
        };
    }

    /**
     * The date in a DatePicker, parsing the typed text too: a DatePicker only commits typed text on
     * Enter or focus loss. Returns null when blank.
     */
    public static java.time.LocalDate date(javafx.scene.control.DatePicker picker) {
        if (picker.getSkin() == null) {
            // not shown yet: the editor text has not been synchronised with the value
            return picker.getValue();
        }
        String typed = picker.getEditor().getText();
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            return picker.getConverter().fromString(typed.trim());
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("\"" + typed.trim() + "\" is not a valid date (MM/DD/YYYY).");
        }
    }

    /** Throws an IllegalArgumentException (shown by FormDialog) when the value is missing. */
    public static <T> T required(T value, String message) {
        if (value == null || value instanceof String s && s.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }
}

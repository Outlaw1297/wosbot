package dev.frostguard.app.panel.profile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.controlsfx.control.CheckComboBox;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.shared.AbstractProfileController;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

/**
 * Collects human-readable labels and editor hints from loaded task panels so
 * bulk edit can mirror the same wording as the task UIs.
 */
public final class TaskSettingLabelCatalog {

    public enum EditorKind {
        CHECKBOX,
        TEXT,
        COMBO
    }

    public record SettingUi(
            ConfigurationKeyEnum key,
            String label,
            EditorKind kind,
            List<String> choices) {
    }

    private static final TaskSettingLabelCatalog INSTANCE = new TaskSettingLabelCatalog();

    private final Map<ConfigurationKeyEnum, SettingUi> byKey = new EnumMap<>(ConfigurationKeyEnum.class);

    TaskSettingLabelCatalog() {
    }

    public static TaskSettingLabelCatalog obtain() {
        return INSTANCE;
    }

    public void ingest(AbstractProfileController controller) {
        if (controller == null) {
            return;
        }
        controller.exportSettingUi().forEach(this::putIfBetter);
    }

    public SettingUi get(ConfigurationKeyEnum key) {
        return byKey.get(key);
    }

    public String labelFor(ConfigurationKeyEnum key) {
        SettingUi ui = byKey.get(key);
        if (ui != null && ui.label() != null && !ui.label().isBlank()) {
            return ui.label();
        }
        return humanize(key == null ? "" : key.name());
    }

    public Map<ConfigurationKeyEnum, SettingUi> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(byKey));
    }

    void putIfBetter(SettingUi ui) {
        if (ui == null || ui.key() == null) {
            return;
        }
        SettingUi existing = byKey.get(ui.key());
        if (existing == null || score(ui) > score(existing)) {
            byKey.put(ui.key(), ui);
        }
    }

    private static int score(SettingUi ui) {
        int score = 0;
        if (ui.label() != null && !ui.label().isBlank()) {
            score += ui.label().length();
        }
        if (ui.kind() == EditorKind.COMBO && ui.choices() != null && !ui.choices().isEmpty()) {
            score += 50;
        }
        if (ui.kind() == EditorKind.CHECKBOX) {
            score += 10;
        }
        return score;
    }

    public static String humanize(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String trimmed = name;
        if (trimmed.endsWith("_BOOL")) {
            trimmed = trimmed.substring(0, trimmed.length() - 5);
        } else if (trimmed.endsWith("_INT")) {
            trimmed = trimmed.substring(0, trimmed.length() - 4);
        } else if (trimmed.endsWith("_STRING")) {
            trimmed = trimmed.substring(0, trimmed.length() - 7);
        }
        String[] words = trimmed.toLowerCase().split("_");
        StringBuilder label = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty() || "task".equals(word) || "bool".equals(word)) {
                continue;
            }
            if (!label.isEmpty()) {
                label.append(' ');
            }
            label.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return label.toString();
    }

    static String resolveGridFieldLabel(Node control) {
        if (control == null || !(control.getParent() instanceof GridPane grid)) {
            // Controls are often wrapped in a VBox inside the value column.
            Node current = control;
            while (current != null && !(current.getParent() instanceof GridPane)) {
                current = current.getParent();
            }
            if (current == null || !(current.getParent() instanceof GridPane parentGrid)) {
                return "";
            }
            Integer row = GridPane.getRowIndex(current);
            if (row == null) {
                row = 0;
            }
            for (Node child : parentGrid.getChildren()) {
                Integer childCol = GridPane.getColumnIndex(child);
                Integer childRow = GridPane.getRowIndex(child);
                if (Objects.equals(childRow, row) && (childCol == null || childCol == 0)
                        && child instanceof Label label
                        && label.getStyleClass().contains("task-field-label")) {
                    return label.getText() == null ? "" : label.getText().trim();
                }
            }
            return "";
        }
        Integer row = GridPane.getRowIndex(control);
        if (row == null) {
            row = 0;
        }
        for (Node child : grid.getChildren()) {
            Integer childCol = GridPane.getColumnIndex(child);
            Integer childRow = GridPane.getRowIndex(child);
            if (Objects.equals(childRow, row) && (childCol == null || childCol == 0)
                    && child instanceof Label label
                    && label.getStyleClass().contains("task-field-label")) {
                return label.getText() == null ? "" : label.getText().trim();
            }
        }
        return "";
    }

    public static SettingUi fromCheckBox(CheckBox control, ConfigurationKeyEnum key) {
        String text = control.getText() == null ? "" : control.getText().trim();
        String grid = resolveGridFieldLabel(control);
        String label = !text.isBlank() ? text : (!grid.isBlank() ? grid : humanize(key.name()));
        return new SettingUi(key, label, EditorKind.CHECKBOX, List.of());
    }

    public static SettingUi fromTextField(TextField control, ConfigurationKeyEnum key) {
        String grid = resolveGridFieldLabel(control);
        String label = !grid.isBlank() ? grid : humanize(key.name());
        return new SettingUi(key, label, EditorKind.TEXT, List.of());
    }

    public static SettingUi fromComboBox(ComboBox<?> control, ConfigurationKeyEnum key) {
        String grid = resolveGridFieldLabel(control);
        String label = !grid.isBlank() ? grid : humanize(key.name());
        List<String> choices = new ArrayList<>();
        if (control.getItems() != null) {
            for (Object item : control.getItems()) {
                if (item != null) {
                    choices.add(String.valueOf(item));
                }
            }
        }
        return new SettingUi(key, label, EditorKind.COMBO, List.copyOf(choices));
    }

    public static SettingUi fromRadio(RadioButton control, ConfigurationKeyEnum key) {
        String text = control.getText() == null ? "" : control.getText().trim();
        String label = !text.isBlank() ? text : humanize(key.name());
        return new SettingUi(key, label, EditorKind.CHECKBOX, List.of());
    }

    public static SettingUi fromCheckCombo(CheckComboBox<?> control, ConfigurationKeyEnum key) {
        String grid = resolveGridFieldLabel(control);
        String label = !grid.isBlank() ? grid : humanize(key.name());
        return new SettingUi(key, label, EditorKind.TEXT, List.of());
    }
}

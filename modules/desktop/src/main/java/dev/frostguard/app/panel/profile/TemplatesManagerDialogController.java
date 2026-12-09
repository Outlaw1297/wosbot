package dev.frostguard.app.panel.profile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import dev.frostguard.api.configs.ConfigTemplateDocument;
import dev.frostguard.engine.service.ConfigTemplateStore;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.stage.Stage;
import javafx.util.StringConverter;

public class TemplatesManagerDialogController {

    @FXML private TabPane tabPane;
    @FXML private ListView<ConfigTemplateDocument> programList;
    @FXML private TextField programNameField;
    @FXML private Button btnProgramCreate;
    @FXML private Button btnProgramLoad;
    @FXML private Button btnProgramRemove;
    @FXML private ListView<ConfigTemplateDocument> taskList;
    @FXML private TextField taskNameField;
    @FXML private ComboBox<ProfileAux> taskTargetCombo;
    @FXML private Button btnTaskCreate;
    @FXML private Button btnTaskApply;
    @FXML private Button btnTaskRemove;
    @FXML private Button btnClose;

    private final ConfigTemplateStore programStore =
            new ConfigTemplateStore(ConfigTemplateDocument.Kind.program);
    private final ConfigTemplateStore taskStore =
            new ConfigTemplateStore(ConfigTemplateDocument.Kind.task);

    private Stage stage;
    private ProfileAux sourceProfile;
    private List<ProfileAux> allProfiles = List.of();
    private boolean programLoaded;
    private boolean taskApplied;
    private ConfigTemplateDocument lastLoadedProgram;
    private ConfigTemplateDocument lastAppliedTask;
    private ProfileAux lastTaskTarget;

    @FXML
    private void initialize() {
        configureList(programList);
        configureList(taskList);
        taskTargetCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ProfileAux profile) {
                return profile == null ? "" : profile.getName();
            }

            @Override
            public ProfileAux fromString(String string) {
                return null;
            }
        });
        taskTargetCombo.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(ProfileAux item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getName());
            }
        });
    }

    void setup(ProfileAux sourceProfile, List<ProfileAux> profiles, Stage stage) {
        this.sourceProfile = sourceProfile;
        this.allProfiles = profiles == null ? List.of() : new ArrayList<>(profiles);
        this.stage = stage;
        taskTargetCombo.setItems(FXCollections.observableArrayList(this.allProfiles));
        if (sourceProfile != null) {
            taskTargetCombo.getSelectionModel().select(sourceProfile);
        } else if (!this.allProfiles.isEmpty()) {
            taskTargetCombo.getSelectionModel().selectFirst();
        }
        reloadLists();
    }

    boolean wasProgramLoaded() {
        return programLoaded;
    }

    boolean wasTaskApplied() {
        return taskApplied;
    }

    ConfigTemplateDocument getLastLoadedProgram() {
        return lastLoadedProgram;
    }

    ConfigTemplateDocument getLastAppliedTask() {
        return lastAppliedTask;
    }

    ProfileAux getLastTaskTarget() {
        return lastTaskTarget;
    }

    @FXML
    private void handleProgramCreate() {
        if (sourceProfile == null) {
            alert(Alert.AlertType.WARNING, "Load a profile first",
                    "Create a program template from the currently loaded profile.");
            return;
        }
        String name = resolveName(programNameField.getText(), "Program template name");
        if (name == null) {
            return;
        }
        try {
            boolean exists = programStore.findByName(name).isPresent();
            if (exists && !confirm("Overwrite '" + name + "'?")) {
                return;
            }
            ConfigTemplateDocument document = new ConfigTemplateDocument(
                    ConfigTemplateDocument.Kind.program,
                    name,
                    sourceProfile.isEnabled(),
                    ProfileTemplateSupport.eligibleConfigsFrom(sourceProfile));
            programStore.save(document, true);
            programNameField.clear();
            reloadLists();
            selectByName(programList, name);
        } catch (IOException ex) {
            alert(Alert.AlertType.ERROR, "Create failed", ex.getMessage());
        }
    }

    @FXML
    private void handleProgramLoad() {
        ConfigTemplateDocument selected = programList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            alert(Alert.AlertType.WARNING, "No template selected", "Select a program template to load.");
            return;
        }
        if (!confirm("Apply '" + selected.getName() + "' to all " + allProfiles.size() + " profiles?")) {
            return;
        }
        lastLoadedProgram = selected;
        programLoaded = true;
        stage.close();
    }

    @FXML
    private void handleProgramRemove() {
        ConfigTemplateDocument selected = programList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        if (!confirm("Remove program template '" + selected.getName() + "'?")) {
            return;
        }
        try {
            programStore.remove(selected.getName());
            reloadLists();
        } catch (IOException ex) {
            alert(Alert.AlertType.ERROR, "Remove failed", ex.getMessage());
        }
    }

    @FXML
    private void handleTaskCreate() {
        if (sourceProfile == null) {
            alert(Alert.AlertType.WARNING, "Load a profile first",
                    "Create a task template from the currently loaded profile.");
            return;
        }
        String name = resolveName(taskNameField.getText(), "Task template name");
        if (name == null) {
            return;
        }
        try {
            boolean exists = taskStore.findByName(name).isPresent();
            if (exists && !confirm("Overwrite '" + name + "'?")) {
                return;
            }
            ConfigTemplateDocument document = new ConfigTemplateDocument(
                    ConfigTemplateDocument.Kind.task,
                    name,
                    null,
                    ProfileTemplateSupport.eligibleConfigsFrom(sourceProfile));
            taskStore.save(document, true);
            taskNameField.clear();
            reloadLists();
            selectByName(taskList, name);
        } catch (IOException ex) {
            alert(Alert.AlertType.ERROR, "Create failed", ex.getMessage());
        }
    }

    @FXML
    private void handleTaskApply() {
        ConfigTemplateDocument selected = taskList.getSelectionModel().getSelectedItem();
        ProfileAux target = taskTargetCombo.getSelectionModel().getSelectedItem();
        if (selected == null) {
            alert(Alert.AlertType.WARNING, "No template selected", "Select a task template to apply.");
            return;
        }
        if (target == null || target.getId() == null) {
            alert(Alert.AlertType.WARNING, "No profile selected", "Choose a destination profile.");
            return;
        }
        if (!confirm("Apply '" + selected.getName() + "' to " + target.getName() + "?")) {
            return;
        }
        lastAppliedTask = selected;
        lastTaskTarget = target;
        taskApplied = true;
        stage.close();
    }

    @FXML
    private void handleTaskRemove() {
        ConfigTemplateDocument selected = taskList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        if (!confirm("Remove task template '" + selected.getName() + "'?")) {
            return;
        }
        try {
            taskStore.remove(selected.getName());
            reloadLists();
        } catch (IOException ex) {
            alert(Alert.AlertType.ERROR, "Remove failed", ex.getMessage());
        }
    }

    @FXML
    private void handleClose() {
        stage.close();
    }

    private void reloadLists() {
        try {
            programList.setItems(FXCollections.observableArrayList(programStore.list()));
            taskList.setItems(FXCollections.observableArrayList(taskStore.list()));
        } catch (IOException ex) {
            alert(Alert.AlertType.ERROR, "Template load failed", ex.getMessage());
        }
    }

    private void configureList(ListView<ConfigTemplateDocument> listView) {
        listView.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(ConfigTemplateDocument item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getName());
            }
        });
    }

    private void selectByName(ListView<ConfigTemplateDocument> listView, String name) {
        listView.getItems().stream()
                .filter(doc -> name.equalsIgnoreCase(doc.getName()))
                .findFirst()
                .ifPresent(doc -> listView.getSelectionModel().select(doc));
    }

    private String resolveName(String typed, String title) {
        String name = typed == null ? "" : typed.trim();
        if (!name.isBlank()) {
            return name;
        }
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.setContentText("Name:");
        Optional<String> result = dialog.showAndWait();
        return result.map(String::trim).filter(value -> !value.isBlank()).orElse(null);
    }

    private boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        alert.setHeaderText(null);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void alert(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}

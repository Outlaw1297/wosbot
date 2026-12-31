package dev.frostguard.app.panel.profile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.ProfileConfigTemplateKeys;
import dev.frostguard.app.shared.AbstractProfileController;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

public class BulkTaskEditDialogController {

    @FXML private Label lblSelection;
    @FXML private VBox profilePickerBox;
    @FXML private VBox vboxProfileList;
    @FXML private HBox tagPickerBox;
    @FXML private FlowPane tagChoices;
    @FXML private Button btnSelectAllProfiles;
    @FXML private Button btnClearProfiles;
    @FXML private ComboBox<ProfileSetupPanel> setupCombo;
    @FXML private ScrollPane setupScroll;
    @FXML private StackPane setupHost;
    @FXML private Button btnCancel;
    @FXML private Button btnApply;

    private Stage stage;
    private ProfileAux seedProfile;
    private List<ProfileAux> availableProfiles = List.of();
    private final List<CheckBox> profileChecks = new ArrayList<>();
    private final List<CheckBox> tagChecks = new ArrayList<>();
    private boolean applyingTagSelection;
    private boolean applied;
    private boolean chooseProfiles;
    private AbstractProfileController activeController;
    private Map<ConfigurationKeyEnum, String> editedValues = Map.of();
    private List<ProfileAux> targets = List.of();

    @FXML
    private void initialize() {
        setupCombo.setItems(FXCollections.observableArrayList(ProfileSetupPanel.all()));
        setupCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ProfileSetupPanel panel) {
                return panel == null ? "" : panel.title();
            }

            @Override
            public ProfileSetupPanel fromString(String string) {
                return null;
            }
        });
        setupCombo.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> showSetup(selected));
    }

    void setup(List<ProfileAux> allProfiles, List<ProfileAux> preselected, ProfileAux seedProfile,
            Stage stage, boolean chooseProfilesInDialog) {
        this.availableProfiles = allProfiles == null ? List.of() : List.copyOf(allProfiles);
        this.seedProfile = seedProfile;
        this.stage = stage;
        this.chooseProfiles = chooseProfilesInDialog || preselected == null || preselected.isEmpty();
        profilePickerBox.setVisible(chooseProfiles);
        profilePickerBox.setManaged(chooseProfiles);
        rebuildProfileChoices(preselected);
        lblSelection.setText(chooseProfiles
                ? "Choose profiles, then edit a setup panel exactly as you would for one account."
                : "Editing one setup panel for " + (preselected == null ? 0 : preselected.size())
                        + " selected profile(s).");
        if (!chooseProfiles && preselected != null) {
            targets = List.copyOf(preselected);
        }
        if (!setupCombo.getItems().isEmpty()) {
            ProfileSetupPanel gather = setupCombo.getItems().stream()
                    .filter(panel -> "Gather".equals(panel.title()))
                    .findFirst()
                    .orElse(setupCombo.getItems().get(0));
            setupCombo.getSelectionModel().select(gather);
        }
    }

    boolean wasApplied() {
        return applied;
    }

    Map<ConfigurationKeyEnum, String> getEditedValues() {
        return editedValues;
    }

    List<ProfileAux> getTargets() {
        return targets;
    }

    @FXML
    private void handleSelectAllProfiles() {
        profileChecks.forEach(check -> check.setSelected(true));
        tagChecks.forEach(check -> check.setSelected(false));
    }

    @FXML
    private void handleClearProfiles() {
        profileChecks.forEach(check -> check.setSelected(false));
        tagChecks.forEach(check -> check.setSelected(false));
    }

    @FXML
    private void handleApply() {
        if (chooseProfiles) {
            targets = collectSelectedProfiles();
            if (targets.isEmpty()) {
                warn("Choose at least one profile.");
                return;
            }
        }
        if (activeController == null) {
            warn("Choose a setup panel to edit.");
            return;
        }
        // Move focus off any text field so pending focus-loss commits finish.
        if (btnApply != null) {
            btnApply.requestFocus();
        }
        LinkedHashMap<ConfigurationKeyEnum, String> values = new LinkedHashMap<>(
                ProfileConfigTemplateKeys.filterKeys(activeController.captureRegisteredValues()));
        if (values.isEmpty()) {
            warn("This setup panel has no template-eligible settings to apply.");
            return;
        }
        editedValues = values;
        applied = true;
        stage.close();
    }

    @FXML
    private void handleCancel() {
        stage.close();
    }

    private void showSetup(ProfileSetupPanel panel) {
        setupHost.getChildren().clear();
        activeController = null;
        if (panel == null) {
            return;
        }
        try {
            AbstractProfileController controller = panel.createController();
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/layout/" + panel.fxmlName() + ".fxml"));
            loader.setController(controller);
            Parent root = loader.load();
            // Do not attach a profile observer: edits stay local until Apply.
            if (seedProfile != null) {
                controller.onProfileLoad(seedProfile);
            }
            setupHost.getChildren().setAll(root);
            activeController = controller;
            if (setupScroll != null) {
                setupScroll.setVvalue(0);
            }
        } catch (IOException | RuntimeException ex) {
            setupHost.getChildren().setAll(new Label("Failed to load " + panel.title() + ": " + ex.getMessage()));
        }
    }

    private void rebuildProfileChoices(List<ProfileAux> preselected) {
        profileChecks.clear();
        vboxProfileList.getChildren().clear();
        rebuildTagChoices();
        Set<Long> preselectedIds = new HashSet<>();
        if (preselected != null) {
            for (ProfileAux profile : preselected) {
                if (profile != null && profile.getId() != null) {
                    preselectedIds.add(profile.getId());
                }
            }
        }
        boolean selectAllByDefault = preselectedIds.isEmpty();
        for (ProfileAux profile : availableProfiles) {
            if (profile == null || profile.getId() == null) {
                continue;
            }
            CheckBox check = new CheckBox(profile.getName());
            check.setUserData(profile);
            check.setSelected(selectAllByDefault || preselectedIds.contains(profile.getId()));
            profileChecks.add(check);
            vboxProfileList.getChildren().add(check);
        }
    }

    private void rebuildTagChoices() {
        tagChecks.clear();
        if (tagChoices == null || tagPickerBox == null) {
            return;
        }
        tagChoices.getChildren().clear();
        List<String> tags = BulkProfileTagSelection.catalog(availableProfiles);
        boolean showTags = chooseProfiles && !tags.isEmpty();
        tagPickerBox.setVisible(showTags);
        tagPickerBox.setManaged(showTags);
        if (!showTags) {
            return;
        }
        for (String tag : tags) {
            CheckBox check = new CheckBox(tag);
            check.selectedProperty().addListener((obs, was, selected) -> applyTagSelection());
            tagChecks.add(check);
            tagChoices.getChildren().add(check);
        }
    }

    private void applyTagSelection() {
        if (applyingTagSelection) {
            return;
        }
        applyingTagSelection = true;
        try {
            List<String> selectedTags = new ArrayList<>();
            for (CheckBox tagCheck : tagChecks) {
                if (tagCheck.isSelected()) {
                    selectedTags.add(tagCheck.getText());
                }
            }
            for (CheckBox profileCheck : profileChecks) {
                if (!(profileCheck.getUserData() instanceof ProfileAux profile)) {
                    continue;
                }
                boolean covered = selectedTags.stream()
                        .anyMatch(tag -> BulkProfileTagSelection.hasTag(profile, tag));
                if (covered) {
                    profileCheck.setSelected(true);
                } else if (hasAnyCatalogTag(profile)) {
                    profileCheck.setSelected(false);
                }
            }
        } finally {
            applyingTagSelection = false;
        }
    }

    private boolean hasAnyCatalogTag(ProfileAux profile) {
        return tagChecks.stream().anyMatch(tag -> BulkProfileTagSelection.hasTag(profile, tag.getText()));
    }

    private List<ProfileAux> collectSelectedProfiles() {
        List<ProfileAux> selected = new ArrayList<>();
        for (CheckBox check : profileChecks) {
            if (check.isSelected() && check.getUserData() instanceof ProfileAux profile) {
                selected.add(profile);
            }
        }
        return selected;
    }

    private void warn(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}

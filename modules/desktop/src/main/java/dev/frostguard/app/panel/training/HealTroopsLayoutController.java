package dev.frostguard.app.panel.training;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.shared.AbstractProfileController;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;

public class HealTroopsLayoutController extends AbstractProfileController {

    @FXML
    private CheckBox checkBoxEnableHealTroops;

    @FXML
    private TextField textFieldIntervalMinutes;

    @FXML
    private TextField textFieldIdleHours;

    @FXML
    private void initialize() {
        registerCheckBox(checkBoxEnableHealTroops, ConfigurationKeyEnum.HEAL_TROOPS_BOOL);
        registerTextField(textFieldIntervalMinutes, ConfigurationKeyEnum.HEAL_TROOPS_INTERVAL_MINUTES_INT);
        registerTextField(textFieldIdleHours, ConfigurationKeyEnum.HEAL_TROOPS_IDLE_HOURS_INT);
        initializeChangeEvents();
        textFieldIntervalMinutes.disableProperty().bind(checkBoxEnableHealTroops.selectedProperty().not());
        textFieldIdleHours.disableProperty().bind(checkBoxEnableHealTroops.selectedProperty().not());
    }
}

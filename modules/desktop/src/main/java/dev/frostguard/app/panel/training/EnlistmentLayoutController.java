package dev.frostguard.app.panel.training;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.shared.AbstractProfileController;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;

public class EnlistmentLayoutController extends AbstractProfileController {

    @FXML
    private CheckBox checkBoxEnableEnlistment;

    @FXML
    private TextField textFieldIntervalMinutes;

    @FXML
    private TextField textFieldIdleHours;

    @FXML
    private void initialize() {
        registerCheckBox(checkBoxEnableEnlistment, ConfigurationKeyEnum.ENLISTMENT_BOOL);
        registerTextField(textFieldIntervalMinutes, ConfigurationKeyEnum.ENLISTMENT_INTERVAL_MINUTES_INT);
        registerTextField(textFieldIdleHours, ConfigurationKeyEnum.ENLISTMENT_IDLE_HOURS_INT);
        initializeChangeEvents();
        textFieldIntervalMinutes.disableProperty().bind(checkBoxEnableEnlistment.selectedProperty().not());
        textFieldIdleHours.disableProperty().bind(checkBoxEnableEnlistment.selectedProperty().not());
    }
}

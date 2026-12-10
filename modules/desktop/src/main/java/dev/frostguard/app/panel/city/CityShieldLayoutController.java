package dev.frostguard.app.panel.city;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.panel.profile.ProfileAux;
import dev.frostguard.app.shared.AbstractProfileController;
import dev.frostguard.app.shared.UtcDateTimeEditor;
import dev.frostguard.app.shared.UtcDateTimeValue;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;

public class CityShieldLayoutController extends AbstractProfileController {

    @FXML
    private CheckBox checkBoxEnableMaintain;

    @FXML
    private CheckBox checkBoxEnableEvent;

    @FXML
    private CheckBox checkBoxPreferFree;

    @FXML
    private CheckBox checkBoxBuyWithGems;

    @FXML
    private ComboBox<String> comboBoxShieldDuration;

    @FXML
    private UtcDateTimeEditor eventStartEditor;

    @FXML
    private TextField textFieldCooldownDays;

    @FXML
    private TextField textFieldReapplyMinutes;

    @FXML
    private void initialize() {
        checkBoxMappings.put(checkBoxEnableMaintain, ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL);
        checkBoxMappings.put(checkBoxEnableEvent, ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL);
        checkBoxMappings.put(checkBoxPreferFree, ConfigurationKeyEnum.CITY_SHIELD_PREFER_FREE_BOOL);
        checkBoxMappings.put(checkBoxBuyWithGems, ConfigurationKeyEnum.CITY_SHIELD_BUY_WITH_GEMS_BOOL);
        registerTextField(textFieldReapplyMinutes, ConfigurationKeyEnum.CITY_SHIELD_REAPPLY_MINUTES_INT);
        registerTextField(textFieldCooldownDays, ConfigurationKeyEnum.CITY_SHIELD_EVENT_COOLDOWN_DAYS_INT);

        comboBoxShieldDuration.getItems().setAll(Arrays.stream(CityShieldDurationEnum.values())
                .map(CityShieldDurationEnum::label)
                .toList());
        comboBoxMappings.put(comboBoxShieldDuration, ConfigurationKeyEnum.CITY_SHIELD_DURATION_STRING);

        eventStartEditor.setPreviewPolicy(UtcDateTimeEditor.PreviewPolicy.ANCHOR_ONLY);
        eventStartEditor.setOnCommit(value ->
                publishWhenReady(
                        ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING,
                        UtcDateTimeValue.formatPersisted(value)));
        eventStartEditor.setOnClear(() ->
                publishWhenReady(ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING, ""));
        eventStartEditor.timerEnabledProperty().bind(checkBoxEnableEvent.selectedProperty());

        initializeChangeEvents();
        textFieldCooldownDays.disableProperty().bind(checkBoxEnableEvent.selectedProperty().not());
        eventStartEditor.disableProperty().bind(checkBoxEnableEvent.selectedProperty().not());
    }

    @Override
    public void onProfileLoad(ProfileAux profile) {
        super.onProfileLoad(profile);
        if (profile == null) {
            eventStartEditor.setDateTime(null);
            return;
        }
        // Read the raw persisted string — castValue(LocalDateTime) turns blank into
        // "next hour" and toString() is ISO, which parsePersisted rejects.
        eventStartEditor.setDateTime(loadSavedEventStart(profile));

        Object durationRaw = profile.getConfiguration(ConfigurationKeyEnum.CITY_SHIELD_DURATION_STRING);
        String duration = durationRaw == null
                ? CityShieldDurationEnum.HOURS_8.label()
                : CityShieldDurationEnum.fromConfig(durationRaw.toString()).label();
        comboBoxShieldDuration.setValue(duration);
    }

    @Override
    public Map<ConfigurationKeyEnum, String> captureRegisteredValues() {
        Map<ConfigurationKeyEnum, String> values = super.captureRegisteredValues();
        LocalDateTime eventStart = eventStartEditor != null ? eventStartEditor.getDateTime() : null;
        values.put(
                ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING,
                eventStart == null ? "" : UtcDateTimeValue.formatPersisted(eventStart));
        return values;
    }

    private static LocalDateTime loadSavedEventStart(ProfileAux profile) {
        return profile.getConfigs().stream()
                .filter(config -> ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING
                        .name().equalsIgnoreCase(config.getName()))
                .map(config -> config.getValue())
                .map(UtcDateTimeValue::parsePersisted)
                .flatMap(java.util.Optional::stream)
                .findFirst()
                .orElse(null);
    }
}

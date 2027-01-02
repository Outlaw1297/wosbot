package dev.frostguard.app.panel.training;

import java.util.Arrays;
import java.util.Map;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.FlameTechStatEnum;
import dev.frostguard.api.configs.ResearchCategoryEnum;
import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;
import dev.frostguard.app.shared.AbstractProfileController;
import dev.frostguard.app.shared.PriorityListView;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;

public class ResearchLayoutController extends AbstractProfileController {

	@FXML
	private CheckBox checkBoxEnableResearch, checkBoxEnableFireCrystalTech, checkBoxEnableFlameTech;

	@FXML
	private ComboBox<String> comboBoxFireCrystalFocus, comboBoxFlameFocus;

	@FXML
	private PriorityListView researchPriorities, flameStatPriorities, warAcademySpecialPriorities;

	@FXML
	private void initialize() {
		registerResearchControls();
		initializeChangeEvents();
	}

	private void registerResearchControls() {
		Map.of(
				checkBoxEnableResearch, ConfigurationKeyEnum.RESEARCH_ENABLED_BOOL,
				checkBoxEnableFireCrystalTech, ConfigurationKeyEnum.FIRE_CRYSTAL_TECH_ENABLED_BOOL,
				checkBoxEnableFlameTech, ConfigurationKeyEnum.FLAME_TECH_ENABLED_BOOL)
				.forEach(this::registerCheckBox);
		comboBoxFireCrystalFocus.getItems().setAll(Arrays.stream(WarAcademyTroopFocusEnum.values())
				.map(WarAcademyTroopFocusEnum::label)
				.toList());
		comboBoxFlameFocus.getItems().setAll(Arrays.stream(WarAcademyTroopFocusEnum.values())
				.map(WarAcademyTroopFocusEnum::label)
				.toList());
		registerComboBox(comboBoxFireCrystalFocus, ConfigurationKeyEnum.FIRE_CRYSTAL_TECH_FOCUS_STRING);
		registerComboBox(comboBoxFlameFocus, ConfigurationKeyEnum.FLAME_TECH_FOCUS_STRING);
		registerPriorityList(researchPriorities, ConfigurationKeyEnum.RESEARCH_PRIORITIES_STRING, ResearchCategoryEnum.class);
		registerPriorityList(flameStatPriorities, ConfigurationKeyEnum.FLAME_TECH_STAT_PRIORITIES_STRING, FlameTechStatEnum.class);
		registerPriorityList(warAcademySpecialPriorities, ConfigurationKeyEnum.WAR_ACADEMY_SPECIAL_PRIORITIES_STRING,
				WarAcademySpecialSkillEnum.class);
	}
}

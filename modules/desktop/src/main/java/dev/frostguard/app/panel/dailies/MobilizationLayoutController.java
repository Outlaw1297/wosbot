package dev.frostguard.app.panel.dailies;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.shared.AbstractProfileController;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;

import java.util.Map;

public class MobilizationLayoutController extends AbstractProfileController {

    @FXML
    private CheckBox checkBoxAllianceMobilization;

    @FXML
    private ComboBox<String> rewardsPercentageCombo;

    @FXML
    private CheckBox buildSpeedupsCheck;
    @FXML
    private CheckBox buyPackageCheck;
    @FXML
    private CheckBox chiefGearCharmCheck;
    @FXML
    private CheckBox chiefGearScoreCheck;
    @FXML
    private CheckBox defeatBeastsCheck;
    @FXML
    private CheckBox fireCrystalCheck;
    @FXML
    private CheckBox gatherResourcesCheck;
    @FXML
    private CheckBox heroGearStoneCheck;
    @FXML
    private CheckBox mythicShardCheck;
    @FXML
    private CheckBox rallyCheck;
    @FXML
    private CheckBox trainTroopsCheck;
    @FXML
    private CheckBox trainingSpeedupsCheck;
    @FXML
    private CheckBox useGemsCheck;
    @FXML
    private CheckBox useSpeedupsCheck;
    @FXML
    private CheckBox expertSkillSpeedupsCheck;
    @FXML
    private CheckBox expertSigilsCheck;
    @FXML
    private CheckBox booksOfKnowledgeCheck;
    @FXML
    private CheckBox petAdvancementCheck;
    @FXML
    private CheckBox advancedWildMarksCheck;

    @FXML
    private TextField minimumPoints200Field;
    @FXML
    private TextField minimumPoints120Field;
    @FXML
    private CheckBox autoAcceptCheck;
    @FXML
    private CheckBox useGemsBottomCheck;

    @FXML
    private CheckBox refreshSharedCheck;
    @FXML
    private CheckBox refreshSpeedupsCheck,
            refreshGemsCheck,
            refreshPurchasesCheck,
            refreshChiefGearCheck,
            refreshHeroGearCheck,
            refreshHeroShardsCheck,
            refreshFireCrystalsCheck,
            refreshPetsCheck,
            refreshTroopTrainingCheck,
            refreshGatheringCheck,
            refreshBeastsCheck,
            refreshPolarTerrorCheck;

    @FXML
    private void initialize() {
        checkBoxMappings.put(checkBoxAllianceMobilization, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BOOL);
        checkBoxMappings.putAll(mobilizationTaskMappings());
        textFieldMappings.put(minimumPoints200Field, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_MINIMUM_POINTS_200_INT);
        textFieldMappings.put(minimumPoints120Field, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_MINIMUM_POINTS_120_INT);
        comboBoxMappings.put(rewardsPercentageCombo, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_REWARDS_PERCENTAGE_STRING);
        bindTaskControlsToMasterSwitch();
        // Added after the binding above: the shared board has its own switch.
        checkBoxMappings.put(refreshSharedCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_SHARED_BOOL);
        sharedRefreshMappings().forEach((checkBox, key) -> {
            checkBoxMappings.put(checkBox, key);
            checkBox.disableProperty().bind(refreshSharedCheck.selectedProperty().not());
        });
        initializeChangeEvents();
    }

    private Map<CheckBox, ConfigurationKeyEnum> mobilizationTaskMappings() {
        return Map.ofEntries(
            Map.entry(buildSpeedupsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BUILD_SPEEDUPS_BOOL),
            Map.entry(buyPackageCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BUY_PACKAGE_BOOL),
            Map.entry(chiefGearCharmCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_CHIEF_GEAR_CHARM_BOOL),
            Map.entry(chiefGearScoreCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_CHIEF_GEAR_SCORE_BOOL),
            Map.entry(defeatBeastsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_DEFEAT_BEASTS_BOOL),
            Map.entry(fireCrystalCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_FIRE_CRYSTAL_BOOL),
            Map.entry(gatherResourcesCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_GATHER_RESOURCES_BOOL),
            Map.entry(heroGearStoneCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_HERO_GEAR_STONE_BOOL),
            Map.entry(mythicShardCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_MYTHIC_SHARD_BOOL),
            Map.entry(rallyCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_RALLY_BOOL),
            Map.entry(trainTroopsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_TRAIN_TROOPS_BOOL),
            Map.entry(trainingSpeedupsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_TRAINING_SPEEDUPS_BOOL),
            Map.entry(useGemsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_USE_GEMS_BOOL),
            Map.entry(useSpeedupsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_USE_SPEEDUPS_BOOL),
            Map.entry(expertSkillSpeedupsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_EXPERT_SKILL_SPEEDUPS_BOOL),
            Map.entry(expertSigilsCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_EXPERT_SIGILS_BOOL),
            Map.entry(booksOfKnowledgeCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BOOKS_OF_KNOWLEDGE_BOOL),
            Map.entry(petAdvancementCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_PET_ADVANCEMENT_BOOL),
            Map.entry(advancedWildMarksCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_ADVANCED_WILD_MARKS_BOOL),
            Map.entry(autoAcceptCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_AUTO_ACCEPT_BOOL),
            Map.entry(useGemsBottomCheck, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_USE_GEMS_FOR_ACCEPT_BOOL)
        );
    }

    private Map<CheckBox, ConfigurationKeyEnum> sharedRefreshMappings() {
        return Map.ofEntries(
            Map.entry(refreshSpeedupsCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_SPEEDUPS_BOOL),
            Map.entry(refreshGemsCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_GEMS_BOOL),
            Map.entry(refreshPurchasesCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_PURCHASES_BOOL),
            Map.entry(refreshChiefGearCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_CHIEF_GEAR_BOOL),
            Map.entry(refreshHeroGearCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_HERO_GEAR_BOOL),
            Map.entry(refreshHeroShardsCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_HERO_SHARDS_BOOL),
            Map.entry(refreshFireCrystalsCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_FIRE_CRYSTALS_BOOL),
            Map.entry(refreshPetsCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_PETS_BOOL),
            Map.entry(refreshTroopTrainingCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_TROOP_TRAINING_BOOL),
            Map.entry(refreshGatheringCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_GATHERING_BOOL),
            Map.entry(refreshBeastsCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_BEASTS_BOOL),
            Map.entry(refreshPolarTerrorCheck, ConfigurationKeyEnum.MOBILIZATION_REFRESH_POLAR_TERROR_BOOL)
        );
    }

    private void bindTaskControlsToMasterSwitch() {
        checkBoxMappings.keySet().stream()
            .filter(checkBox -> checkBox != checkBoxAllianceMobilization)
            .forEach(checkBox -> checkBox.disableProperty().bind(checkBoxAllianceMobilization.selectedProperty().not()));

        minimumPoints200Field.disableProperty().bind(checkBoxAllianceMobilization.selectedProperty().not());
        minimumPoints120Field.disableProperty().bind(checkBoxAllianceMobilization.selectedProperty().not());
        rewardsPercentageCombo.disableProperty().bind(checkBoxAllianceMobilization.selectedProperty().not());
    }
}

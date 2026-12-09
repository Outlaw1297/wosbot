package dev.frostguard.app.panel.profile;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import dev.frostguard.app.panel.alliance.AllianceChampionshipLayoutController;
import dev.frostguard.app.panel.alliance.AllianceLayoutController;
import dev.frostguard.app.panel.alliance.AllianceShopController;
import dev.frostguard.app.panel.city.CityEventsExtraLayoutController;
import dev.frostguard.app.panel.city.CityEventsLayoutController;
import dev.frostguard.app.panel.city.CityShieldLayoutController;
import dev.frostguard.app.panel.city.CityUpgradesLayoutController;
import dev.frostguard.app.panel.combat.BearTrapLayoutController;
import dev.frostguard.app.panel.combat.BeastHuntingLayoutController;
import dev.frostguard.app.panel.combat.PolarTerrorLayoutController;
import dev.frostguard.app.panel.dailies.ChiefOrderLayoutController;
import dev.frostguard.app.panel.dailies.EventsLayoutController;
import dev.frostguard.app.panel.dailies.MobilizationLayoutController;
import dev.frostguard.app.panel.economy.GatherLayoutController;
import dev.frostguard.app.panel.economy.ShopLayoutController;
import dev.frostguard.app.panel.heroes.ExpertsLayoutController;
import dev.frostguard.app.panel.heroes.IntelLayoutController;
import dev.frostguard.app.panel.misc.FishingLayoutController;
import dev.frostguard.app.panel.misc.SkipTutorialLayoutController;
import dev.frostguard.app.panel.pets.PetsLayoutController;
import dev.frostguard.app.panel.training.EnlistmentLayoutController;
import dev.frostguard.app.panel.training.HealTroopsLayoutController;
import dev.frostguard.app.panel.training.ResearchLayoutController;
import dev.frostguard.app.panel.training.TrainingLayoutController;
import dev.frostguard.app.shared.AbstractProfileController;

/**
 * Sidebar task-setup panels that bulk edit can host as a live copy of the
 * single-account editors.
 */
public record ProfileSetupPanel(
        String fxmlName,
        String title,
        Supplier<AbstractProfileController> controllerFactory) {

    private static final List<ProfileSetupPanel> PANELS = List.of(
            panel("CityUpgradesLayout", "City Upgrades", CityUpgradesLayoutController::new),
            panel("CityShieldLayout", "City Shield", CityShieldLayoutController::new),
            panel("CityEventsLayout", "City Events", CityEventsLayoutController::new),
            panel("CityEventsExtraLayout", "Extra City Events", CityEventsExtraLayoutController::new),
            panel("PolarTerrorLayout", "Rally", PolarTerrorLayoutController::new),
            panel("ShopLayout", "Shop", ShopLayoutController::new),
            panel("GatherLayout", "Gather", GatherLayoutController::new),
            panel("IntelLayout", "Intel", IntelLayoutController::new),
            panel("AllianceLayout", "Alliance", AllianceLayoutController::new),
            panel("AllianceChampionshipLayout", "Alliance Championship", AllianceChampionshipLayoutController::new),
            panel("AllianceShop", "Alliance Shop", AllianceShopController::new),
            panel("AllianceMobilizationLayout", "Alliance Mobilization", MobilizationLayoutController::new),
            panel("BearTrapLayout", "Bear Trap", BearTrapLayoutController::new),
            panel("BeastHuntingLayout", "Beast Hunting", BeastHuntingLayoutController::new),
            panel("FishingLayout", "Fishing Tournament", FishingLayoutController::new),
            panel("TrainingLayout", "Training", TrainingLayoutController::new),
            panel("HealTroopsLayout", "Heal Troops", HealTroopsLayoutController::new),
            panel("EnlistmentLayout", "Enlistment", EnlistmentLayoutController::new),
            panel("ResearchLayout", "Research", ResearchLayoutController::new),
            panel("PetsLayout", "Pets", PetsLayoutController::new),
            panel("EventsLayout", "Events", EventsLayoutController::new),
            panel("ExpertsLayout", "Experts", ExpertsLayoutController::new),
            panel("ChiefOrderLayout", "Chief Order", ChiefOrderLayoutController::new),
            panel("SkipTutorialLayout", "Skip Tutorial", SkipTutorialLayoutController::new));

    public static List<ProfileSetupPanel> all() {
        return PANELS.stream()
                .sorted(Comparator.comparing(ProfileSetupPanel::title, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public AbstractProfileController createController() {
        return Objects.requireNonNull(controllerFactory.get(), "controller");
    }

    private static ProfileSetupPanel panel(String fxmlName, String title,
            Supplier<? extends AbstractProfileController> factory) {
        return new ProfileSetupPanel(fxmlName, title, factory::get);
    }
}

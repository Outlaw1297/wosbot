package dev.frostguard.tasks.city;

import java.util.List;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.FlameTechStatEnum;
import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.PriorityItemData;
import dev.frostguard.engine.config.PriorityConfigResolver;

/**
 * Chooses the next War Academy node from troop focus, Flame stat order, and
 * the enabled special skills.
 */
final class WarAcademyResearchPolicy {

    static final String DEFAULT_STAT_PRIORITIES =
            "attack:Attack:1:true|lethality:Lethality:2:true|defense:Defense:3:true|health:Health:4:true";
    static final String DEFAULT_SPECIAL_PRIORITIES =
            "starfire:Marksman Starfire:1:true|healing-cost:Healing Resource Cost:2:true|"
                    + "healing-time:Healing Time:3:true|training-cost:Training Cost:4:true|"
                    + "indomitable-wall:Indomitable Wall:5:true|meridian-phalanx:Meridian Phalanx:6:true|"
                    + "solar-supremacy:Solar Supremacy:7:true";

    private final WarAcademyTroopFocusEnum fireCrystalFocus;
    private final WarAcademyTroopFocusEnum flameFocus;
    private final List<PriorityItemData> flameStats;
    private final List<PriorityItemData> specials;

    WarAcademyResearchPolicy(
            WarAcademyTroopFocusEnum fireCrystalFocus,
            WarAcademyTroopFocusEnum flameFocus,
            List<PriorityItemData> flameStats,
            List<PriorityItemData> specials) {
        this.fireCrystalFocus = fireCrystalFocus == null ? WarAcademyTroopFocusEnum.EVEN : fireCrystalFocus;
        this.flameFocus = flameFocus == null ? WarAcademyTroopFocusEnum.EVEN : flameFocus;
        this.flameStats = flameStats == null ? List.of() : List.copyOf(flameStats);
        this.specials = specials == null ? List.of() : List.copyOf(specials);
    }

    static WarAcademyResearchPolicy from(AccountDescriptor profile) {
        if (profile == null) {
            return defaults();
        }
        return new WarAcademyResearchPolicy(
                WarAcademyTroopFocusEnum.fromConfig(profile.getConfig(
                        ConfigurationKeyEnum.FIRE_CRYSTAL_TECH_FOCUS_STRING, String.class)),
                WarAcademyTroopFocusEnum.fromConfig(profile.getConfig(
                        ConfigurationKeyEnum.FLAME_TECH_FOCUS_STRING, String.class)),
                rankings(profile, ConfigurationKeyEnum.FLAME_TECH_STAT_PRIORITIES_STRING, DEFAULT_STAT_PRIORITIES),
                rankings(profile, ConfigurationKeyEnum.WAR_ACADEMY_SPECIAL_PRIORITIES_STRING,
                        DEFAULT_SPECIAL_PRIORITIES));
    }

    static WarAcademyResearchPolicy defaults() {
        return new WarAcademyResearchPolicy(
                WarAcademyTroopFocusEnum.EVEN,
                WarAcademyTroopFocusEnum.EVEN,
                parse(DEFAULT_STAT_PRIORITIES),
                parse(DEFAULT_SPECIAL_PRIORITIES));
    }

    WarAcademyTroopFocusEnum fireCrystalFocus() {
        return fireCrystalFocus;
    }

    WarAcademyTroopFocusEnum flameFocus() {
        return flameFocus;
    }

    boolean accepts(WarAcademyResearchRoutine.Tree tree, WarAcademyNodeClassifier.Node node) {
        if (node == null || !node.named()) {
            return tree == WarAcademyResearchRoutine.Tree.FIRE_CRYSTAL
                    && fireCrystalFocus == WarAcademyTroopFocusEnum.EVEN;
        }
        WarAcademyTroopFocusEnum focus = tree == WarAcademyResearchRoutine.Tree.FLAME
                ? flameFocus
                : fireCrystalFocus;
        if (focus != WarAcademyTroopFocusEnum.EVEN
                && node.troop() != null
                && node.troop() != focus) {
            return false;
        }
        if (node.special() != null) {
            return enabled(specials, node.special().configKey(), node.special().label());
        }
        if (tree == WarAcademyResearchRoutine.Tree.FLAME && node.stat() != null) {
            return enabled(flameStats, node.stat().configKey(), node.stat().label());
        }
        return true;
    }

    /**
     * Lower is better. Enabled Flame stats keep their list rank. Enabled specials
     * follow after every enabled stat. Other accepted Fire Crystal nodes sit last.
     */
    int rank(WarAcademyResearchRoutine.Tree tree, WarAcademyNodeClassifier.Node node) {
        if (!accepts(tree, node)) {
            return Integer.MAX_VALUE;
        }
        if (tree == WarAcademyResearchRoutine.Tree.FLAME && node.stat() != null) {
            return rankOf(flameStats, node.stat().configKey(), node.stat().label(), 20);
        }
        if (node.special() != null) {
            return 100 + rankOf(specials, node.special().configKey(), node.special().label(), 20);
        }
        return 200;
    }

    private static boolean enabled(List<PriorityItemData> items, String key, String label) {
        if (items.isEmpty()) {
            return true;
        }
        return items.stream().anyMatch(item -> item.isEnabled() && matches(item, key, label));
    }

    private static int rankOf(List<PriorityItemData> items, String key, String label, int fallback) {
        return items.stream()
                .filter(item -> matches(item, key, label))
                .map(PriorityItemData::getPriority)
                .findFirst()
                .orElse(fallback);
    }

    private static boolean matches(PriorityItemData item, String key, String label) {
        return item.matchesTag(key)
                || (item.getName() != null && item.getName().equalsIgnoreCase(label))
                || (item.getIdentifier() != null && item.getIdentifier().equalsIgnoreCase(label));
    }

    private static List<PriorityItemData> rankings(
            AccountDescriptor profile, ConfigurationKeyEnum key, String fallback) {
        List<PriorityItemData> saved = PriorityConfigResolver.activeRankings(profile, key);
        if (!saved.isEmpty() || hasSaved(profile, key)) {
            return PriorityConfigResolver.allRankings(profile, key);
        }
        return parse(fallback);
    }

    private static boolean hasSaved(AccountDescriptor profile, ConfigurationKeyEnum key) {
        String raw = profile.getConfig(key, String.class);
        return raw != null && !raw.isBlank();
    }

    private static List<PriorityItemData> parse(String raw) {
        return java.util.stream.Stream.of(raw.split("\\|"))
                .map(PriorityItemData::fromConfigString)
                .filter(item -> item != null)
                .toList();
    }
}

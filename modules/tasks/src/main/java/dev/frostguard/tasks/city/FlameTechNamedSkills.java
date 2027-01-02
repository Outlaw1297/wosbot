package dev.frostguard.tasks.city;

import java.util.ArrayList;
import java.util.List;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Flame Tech named skills sit on unique nodes: Indomitable Wall, Meridian
 * Phalanx, and Starfire have 3 levels; Solar Supremacy has 15. MAX nodes are
 * found here so a missed badge read can still open the dialog.
 */
final class FlameTechNamedSkills {

    record Skill(WarAcademySpecialSkillEnum special, TemplatesEnum template, FlameTechScreen.Tab tab) {
    }

    private static final Skill[] SKILLS = {
            new Skill(WarAcademySpecialSkillEnum.INDOMITABLE_WALL,
                    TemplatesEnum.FLAME_TECH_INDOMITABLE_WALL, FlameTechScreen.Tab.INFANTRY),
            new Skill(WarAcademySpecialSkillEnum.MERIDIAN_PHALANX,
                    TemplatesEnum.FLAME_TECH_MERIDIAN_PHALANX, FlameTechScreen.Tab.LANCER),
            new Skill(WarAcademySpecialSkillEnum.STARFIRE,
                    TemplatesEnum.FLAME_TECH_STARFIRE, FlameTechScreen.Tab.MARKSMAN),
            new Skill(WarAcademySpecialSkillEnum.SOLAR_SUPREMACY,
                    TemplatesEnum.FLAME_TECH_SOLAR_SUPREMACY_INFANTRY, FlameTechScreen.Tab.INFANTRY),
            new Skill(WarAcademySpecialSkillEnum.SOLAR_SUPREMACY,
                    TemplatesEnum.FLAME_TECH_SOLAR_SUPREMACY_LANCER, FlameTechScreen.Tab.LANCER),
            new Skill(WarAcademySpecialSkillEnum.SOLAR_SUPREMACY,
                    TemplatesEnum.FLAME_TECH_SOLAR_SUPREMACY_MARKSMAN, FlameTechScreen.Tab.MARKSMAN),
    };

    private FlameTechNamedSkills() {
    }

    static List<FlameTechScreen.Candidate> visible(RawImageData frame, FlameTechScreen.Tab tab) {
        return locate(frame, tab, false);
    }

    static List<FlameTechScreen.Candidate> incomplete(RawImageData frame, FlameTechScreen.Tab tab) {
        return locate(frame, tab, true);
    }

    private static List<FlameTechScreen.Candidate> locate(
            RawImageData frame, FlameTechScreen.Tab tab, boolean incompleteOnly) {
        List<FlameTechScreen.Candidate> found = new ArrayList<>();
        if (frame == null || tab == null) {
            return found;
        }
        for (Skill skill : SKILLS) {
            if (skill.tab() != tab) {
                continue;
            }
            ImageSearchResultData match = OpenCvPatternLocator.locatePattern(
                    frame,
                    skill.template().getTemplate(),
                    FlameTechScreen.TREE.topLeft(),
                    FlameTechScreen.TREE.bottomRight(),
                    82.0);
            if (match == null || !match.isFound() || match.getPoint() == null) {
                continue;
            }
            PointData tap = match.getPoint();
            String badge = WarAcademyBadgeScanner.nearestBadge(frame, FlameTechScreen.TREE, tap);
            if (incompleteOnly && WarAcademyBadgeParser.maxed(badge)) {
                continue;
            }
            if (incompleteOnly
                    && WarAcademyBadgeParser.parse(badge)
                            .filter(parsed -> !parsed.incomplete())
                            .isPresent()) {
                continue;
            }
            String label = incompleteOnly && badge != null && !badge.isBlank()
                    ? badge
                    : skill.special().label();
            found.add(new FlameTechScreen.Candidate(tap, label));
        }
        return found;
    }
}

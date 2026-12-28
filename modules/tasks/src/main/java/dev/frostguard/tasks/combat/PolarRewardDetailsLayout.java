package dev.frostguard.tasks.combat;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.PolarTerrorExpertBonusState;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.engine.nav.CommonGameAreas;

final class PolarRewardDetailsLayout {

    enum Mapping {
        NO_EXPERT_BONUS,
        CONFIRMED_EXPERT_BONUS
    }

    record Resolution(PolarTerrorExpertBonusState effectiveState, Mapping mapping, boolean persistExistence) {
    }

    interface Reader {
        boolean expertBonusVisible();

        Integer specialRewards(Mapping mapping);
    }

    record Reading(Resolution resolution, Integer remaining) {
    }

    private static final Pattern EXPERT_BONUS = Pattern.compile(".*expert\\s*bonus.*");
    private static final Pattern SPECIAL_REWARDS = Pattern.compile(".*special\\s*rewards\\s*\\(?\\s*(\\d+)\\s*left.*");

    private PolarRewardDetailsLayout() {
    }

    static boolean isExpertBonus(String text) {
        return text != null && EXPERT_BONUS.matcher(text.toLowerCase(Locale.ROOT)).matches();
    }

    static boolean isSpecialRewards(String text) {
        return text != null && SPECIAL_REWARDS.matcher(text.toLowerCase(Locale.ROOT)).matches();
    }

    static int specialRewardsCount(String text) {
        Matcher matcher = SPECIAL_REWARDS.matcher(text.toLowerCase(Locale.ROOT));
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not a Special Rewards header: " + text);
        }
        return Integer.parseInt(matcher.group(1));
    }

    static AreaData headerArea(Mapping mapping) {
        return mapping == Mapping.CONFIRMED_EXPERT_BONUS
                ? CommonGameAreas.POLAR_SPECIAL_REWARDS_WITH_EXPERT_HEADER
                : CommonGameAreas.POLAR_SPECIAL_REWARDS_WITHOUT_EXPERT_HEADER;
    }

    static Resolution resolve(PolarTerrorExpertBonusState configuredState, boolean expertBonusDetected) {
        if (configuredState == PolarTerrorExpertBonusState.NOT_DEFINED) {
            return expertBonusDetected
                    ? new Resolution(PolarTerrorExpertBonusState.EXIST, Mapping.CONFIRMED_EXPERT_BONUS, true)
                    : new Resolution(PolarTerrorExpertBonusState.NOT_CONFIRMED, Mapping.NO_EXPERT_BONUS, false);
        }
        return configuredState == PolarTerrorExpertBonusState.EXIST
                ? new Resolution(configuredState, Mapping.CONFIRMED_EXPERT_BONUS, false)
                : new Resolution(configuredState, Mapping.NO_EXPERT_BONUS, false);
    }

    /**
     * Reads the Special Rewards count from the layout in use. Without a configured
     * layout, a count found below the Expert Bonus position is used for this read
     * even when the Expert Bonus header itself was not recognized.
     */
    static Reading read(PolarTerrorExpertBonusState configuredState, Reader reader) {
        boolean probing = configuredState == PolarTerrorExpertBonusState.NOT_DEFINED;
        Resolution resolution = resolve(configuredState, probing && reader.expertBonusVisible());
        Integer remaining = reader.specialRewards(resolution.mapping());
        if (remaining == null && probing && resolution.mapping() == Mapping.NO_EXPERT_BONUS) {
            Integer belowExpertBonus = reader.specialRewards(Mapping.CONFIRMED_EXPERT_BONUS);
            if (belowExpertBonus != null) {
                return new Reading(new Resolution(PolarTerrorExpertBonusState.NOT_CONFIRMED,
                        Mapping.CONFIRMED_EXPERT_BONUS, false), belowExpertBonus);
            }
        }
        return new Reading(resolution, remaining);
    }
}

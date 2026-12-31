package dev.frostguard.engine.helper;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;

/**
 * Finds the Farm beside the Bakery in the City view and places its reward search
 * relative to the Farm's barn roof.
 */
public final class FarmCityView {

    public static final int ANCHOR_THRESHOLD = 85;

    // The reward bubble sits left of the barn roof. Measured on the 2026-11-12 Farm
    // frame and scaled to the Bakery view's zoom.
    private static final int REWARD_OFFSET_X = -150;
    private static final int REWARD_OFFSET_Y = 25;
    private static final int REWARD_HALF_WIDTH = 80;
    private static final int REWARD_HALF_HEIGHT = 70;

    private static final PointData TARGET_ANCHOR = new PointData(450, 500);
    private static final int MAX_PAN = 400;

    private FarmCityView() {}

    public static TemplateSearchHelper.SearchConfig anchorSearch() {
        return TemplateSearchHelper.SearchConfig.builder()
                .withArea(CommonGameAreas.FARM_BUILDING_ANCHOR_SEARCH)
                .withThreshold(ANCHOR_THRESHOLD)
                .withMaxAttempts(2)
                .withDelay(300L)
                .build();
    }

    public static TemplatesEnum anchorTemplate() {
        return TemplatesEnum.FARM_BUILDING_ANCHOR;
    }

    public static AreaData rewardArea(PointData anchor) {
        int x = anchor.getX() + REWARD_OFFSET_X;
        int y = anchor.getY() + REWARD_OFFSET_Y;
        return AreaData.of(x - REWARD_HALF_WIDTH, y - REWARD_HALF_HEIGHT,
                x + REWARD_HALF_WIDTH, y + REWARD_HALF_HEIGHT);
    }

    /** True when the whole reward search lies on the uncovered part of the City view. */
    public static boolean rewardInView(PointData anchor) {
        AreaData area = rewardArea(anchor);
        AreaData visible = CommonGameAreas.FARM_REWARD_VISIBLE_AREA;
        return area.topLeft().getX() >= visible.topLeft().getX()
                && area.topLeft().getY() >= visible.topLeft().getY()
                && area.bottomRight().getX() <= visible.bottomRight().getX()
                && area.bottomRight().getY() <= visible.bottomRight().getY();
    }

    /** End of a drag from {@link CommonGameAreas#FARM_PAN_FROM} that moves the anchor toward its target. */
    static PointData panTarget(PointData anchor) {
        PointData from = CommonGameAreas.FARM_PAN_FROM;
        int x = from.getX() + clamp(TARGET_ANCHOR.getX() - anchor.getX());
        int y = from.getY() + clamp(TARGET_ANCHOR.getY() - anchor.getY());
        return new PointData(Math.max(60, Math.min(660, x)), Math.max(250, Math.min(1000, y)));
    }

    public static ImageSearchResultData detectReward(PointData anchor, BuildingRewardDetector.Matcher matcher) {
        BuildingRewardDetector.RewardSearch search =
                BuildingRewardDetector.searchFor(NavigationHelper.BuildingDestination.FARM);
        return matcher.locate(search.template(), TemplateSearchHelper.SearchConfig.builder()
                .withArea(rewardArea(anchor))
                .withThreshold(search.threshold())
                .withMaxAttempts(search.maxAttempts())
                .withDelay(search.delayMillis())
                .build());
    }

    private static int clamp(int delta) {
        return Math.max(-MAX_PAN, Math.min(MAX_PAN, delta));
    }
}

package dev.frostguard.engine.nav;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;

/**
 * Coordinate catalogue for interactive game regions and OCR zones.
 * All values target the standard 720 × 1280 viewport.
 */
public final class CommonGameAreas {

    // Event shortcuts sit in two bands: the inset city art and the right-hand
    // column. Sign-in/Deals push the column slot down; keep the top edge under
    // the HUD bar and the bottom above the pet/mail buttons.
    public static final AreaData FISHING_HOME_ENTRY = AreaData.of(475, 115, 720, 580);
    public static final AreaData FISHING_TOURNAMENT_TAB = AreaData.of(45, 105, 225, 175);
    public static final AreaData FISHING_ICE_CAST_BUTTON = AreaData.of(370, 1140, 670, 1240);
    public static final AreaData FISHING_FREE_BAIT = AreaData.of(497, 1095, 579, 1129);
    public static final AreaData FISHING_DEPTH = AreaData.of(20, 20, 140, 93);
    public static final AreaData FISHING_DEPTH_HUD = AreaData.of(0, 0, 175, 100);
    public static final AreaData FISHING_CAPACITY_HUD = AreaData.of(0, 108, 175, 157);
    public static final AreaData FISHING_PROTECTION_HUD = AreaData.of(0, 167, 175, 215);
    public static final AreaData FISHING_CURRENT_DEPTH = AreaData.of(20, 20, 150, 63);
    // Keep the lower/right HUD border outside the text region.
    public static final AreaData FISHING_MAXIMUM_DEPTH = AreaData.of(35, 64, 125, 91);
    public static final AreaData FISHING_LINE_LENGTH = AreaData.of(145, 870, 225, 905);
    public static final AreaData FISHING_HAUL_HEADING = AreaData.of(265, 193, 455, 264);
    public static final AreaData FISHING_HAUL_EXIT_LABEL = AreaData.of(170, 1090, 275, 1147);
    public static final AreaData FISHING_HAUL_EXIT_BUTTON = AreaData.of(100, 1090, 325, 1155);
    // New Guide celebration on 720x1280, measured 9 November 2026 from the Sea Urchin card.
    // "Congratulations on earning a new Guide!" is about y=250-280. "Tap anywhere to continue"
    // is about y=890-920. The card sits between them, so the dismiss tap stays on the hint.
    public static final AreaData FISHING_GUIDE_HEADING = AreaData.of(40, 220, 680, 320);
    public static final AreaData FISHING_GUIDE_CONTINUE = AreaData.of(80, 860, 640, 960);
    public static final AreaData FISHING_GUIDE_CONTINUE_TAP = AreaData.of(180, 880, 540, 940);

    private CommonGameAreas() {}

    // ── micro-factories ──────────────────────────────────────────────

    private static AreaData region(int x1, int y1, int x2, int y2) {
        return new AreaData(new PointData(x1, y1), new PointData(x2, y2));
    }

    private static PointData point(int x, int y) {
        return new PointData(x, y);
    }

    // ── account / energy panel ───────────────────────────────────────

    // Home/World Chief avatar control on 720x1280 (measured MainA debug capture).
    // The older inner box (24,24)-(61,61) only covered the portrait fill; the full
    // tappable chrome is the top-left circle including its ring.
    public static final AreaData PROFILE_AVATAR        = region(0, 1, 92, 78);
    // The can and stamina value remain in this HUD band in both City and World.
    public static final AreaData HUD_STAMINA_ENTRY     = region(24, 100, 82, 112);
    // City Bonus entry under the Chief avatar on Home/World (720x1280).
    public static final AreaData CITY_BONUS_ENTRY      = region(1, 110, 70, 175);
    public static final AreaData CITY_BONUS_TITLE_AREA = region(70, 15, 320, 75);
    public static final AreaData CITY_BONUS_WARS_TAB   = region(30, 95, 220, 155);
    public static final AreaData CITY_SHIELD_ROW       = region(20, 175, 700, 320);
    public static final AreaData CITY_SHIELD_TIMER_OCR = region(322, 266, 458, 300);
    public static final AreaData CITY_SHIELD_CATALOG   = region(20, 200, 700, 1200);
    // Obtain more / Purchase gem dialogs after tapping Use with Owned: 0.
    public static final AreaData CITY_SHIELD_BUY_DIALOG_SEARCH = region(60, 250, 660, 980);
    public static final AreaData CITY_SHIELD_OBTAIN_TITLE_OCR  = region(180, 250, 540, 330);
    // Dialog header "Obtain more". Live 720x1280 frames put it near y=140.
    public static final AreaData CITY_SHIELD_DIALOG_TITLE_OCR  = region(180, 118, 540, 168);
    // Obtain more item name sits under the dialog title, left of Buy & Use.
    public static final AreaData CITY_SHIELD_OBTAIN_ITEM_OCR   = region(168, 208, 500, 252);
    public static final AreaData CITY_SHIELD_PURCHASE_TITLE_OCR = region(180, 360, 540, 460);
    public static final AreaData STAMINA_OCR_AREA      = region(324, 255, 477, 289);
    // The fraction's slash reaches this row below the digits.
    public static final int STAMINA_FRACTION_SLASH_Y   = 281;
    public static final AreaData WELCOME_BACK_TITLE    = region(170, 170, 550, 340);
    public static final AreaData WELCOME_BACK_CONFIRM  = region(150, 880, 570, 1140);
    public static final AreaData OVERVIEW_PANEL_TITLE  = region(0, 320, 200, 395);
    // White "Overview" sits on the blue header at y=346-368; the snow cap above it is not the title.
    public static final AreaData OVERVIEW_PANEL_TITLE_OCR = region(10, 340, 180, 375);
    public static final AreaData OVERVIEW_PANEL_CLOSE  = region(680, 350, 698, 368);
    // Task List covers the city and the Pets button. Title and close were measured
    // on the 2026-12-31 MainA frame: the word sits at y=347-369 and the X at x=670-695.
    public static final AreaData TASK_LIST_TITLE = region(20, 340, 180, 375);
    public static final AreaData TASK_LIST_CLOSE = region(670, 344, 696, 368);
    public static final AreaData SPENT_STAMINA_OCR_AREA = region(540, 1215, 590, 1245);
    // Start right of the stamina icon, which shifts toward a one-digit cost.
    public static final AreaData SPENT_STAMINA_PLAIN_OCR_AREA = region(544, 1215, 590, 1245);
    public static final AreaData SPENT_STAMINA_PLAIN_CHECK_OCR_AREA = region(546, 1216, 592, 1248);
    // English "Tap anywhere to exit" hints are rendered in this lower strip on result overlays.
    public static final AreaData STARTUP_EXIT_HINT_OCR_AREA = region(0, 1160, 719, 1279);
    public static final AreaData STARTUP_EXIT_HINT_TAP_AREA = region(180, 1160, 540, 1279);
    /** "Skip" pill on story scenes; it was centred at (631, 95) in every saved frame (720×1280). */
    public static final AreaData STARTUP_STORY_SKIP_AREA = region(537, 44, 715, 140);
    // Newest message of a chat-style story scene (720×1280). The bubble area is the part shared by
    // left- and right-hand speakers; the name plate sits on the speaker's side only.
    public static final AreaData STARTUP_CHAT_BUBBLE_AREA = region(255, 1022, 600, 1145);
    public static final AreaData STARTUP_CHAT_BELOW_BUBBLE_AREA = region(255, 1156, 555, 1172);
    public static final AreaData STARTUP_CHAT_LEFT_NAME_AREA = region(45, 1140, 175, 1170);
    public static final AreaData STARTUP_CHAT_RIGHT_NAME_AREA = region(565, 1140, 695, 1170);
    public static final AreaData STARTUP_CHAT_ADVANCE_TAP_AREA = region(280, 1040, 540, 1130);
    /** Frontier / Tundra path signs on the trek hub (720×1280). */
    public static final AreaData STARTUP_TREK_HUB_OCR_AREA = region(80, 320, 640, 720);
    // First-visit Alliance Championship overlay on 720x1280. The white
    // "Tap anywhere to exit" glyphs run about y=1143-1160 and x=232-486,
    // just above the result-overlay band, so that band misses this line.
    public static final AreaData ALLIANCE_CHAMPIONSHIP_INTRO_EXIT_OCR_AREA = region(200, 1128, 520, 1176);
    public static final AreaData ALLIANCE_CHAMPIONSHIP_INTRO_EXIT_TAP_AREA = region(232, 1143, 486, 1160);

    // Survivor Status gives deterministic City camera navigation to these newer buildings.
    // Both flows use fixed controls measured from the standard 720 x 1280 viewport.
    public static final AreaData SURVIVOR_STATUS_ENTRY = region(238, 0, 366, 30);
    // Alliance Notice title band on the 720x1280 dialog. The close control sits
    // in the dialog's top-right corner; Confirmation is not used to dismiss it.
    public static final AreaData ALLIANCE_NOTICE_TITLE = region(240, 140, 490, 180);
    public static final AreaData ALLIANCE_NOTICE_CLOSE = region(645, 140, 685, 175);
    // The trap popup's Rally button moves with the camera (seen from y=467 to
    // y=1068, usually near y=1030), so the full height stays searchable. Only the
    // left strip is cut off: the "Rally" labels of the War screens match the same
    // template there, near x=70, and scroll with the list.
    public static final AreaData BEAR_RALLY_BUTTON_AREA = region(140, 0, 720, 1280);
    // World-map object popups cover the search button until they are closed.
    public static final AreaData WORLD_MAP_POPUP_ACTION = region(40, 740, 680, 990);
    public static final AreaData SURVIVOR_STATUS_BAKERY_ENTRY = region(41, 721, 124, 808);
    public static final AreaData SURVIVOR_STATUS_BAKERY_GO = region(162, 626, 326, 674);
    public static final AreaData SURVIVOR_STATUS_BAKERY_UNFOCUS = region(166, 669, 618, 860);
    public static final PointData SURVIVOR_STATUS_BAKERY_RESET_FROM = point(355, 664);
    public static final PointData SURVIVOR_STATUS_BAKERY_RESET_TO = point(351, 900);
    public static final PointData SURVIVOR_STATUS_FARM_SCROLL_FROM = point(344, 934);
    public static final PointData SURVIVOR_STATUS_FARM_SCROLL_TO = point(341, 600);
    /** Default-duration swipes left Survivor Status at the top on 2026-12-31. */
    public static final int SURVIVOR_STATUS_FARM_SCROLL_MS = 800;

    // Cancel on the "Quit game?" confirmation raised by Back on a bare screen.
    // Measured from the live heal miss frame (720x1280); button spans roughly x=80..335, y=753..823.
    public static final PointData QUIT_GAME_DIALOG_CANCEL = point(207, 789);
    // Standard two-button Confirmation dialog, shared by Quit game and formation prompts.
    public static final AreaData CONFIRMATION_DIALOG_TITLE = region(180, 400, 540, 520);
    public static final AreaData CONFIRMATION_DIALOG_BODY = region(90, 510, 630, 700);
    public static final AreaData CONFIRMATION_DIALOG_LEFT_LABEL = region(90, 765, 330, 815);
    public static final AreaData CONFIRMATION_DIALOG_RIGHT_LABEL = region(390, 765, 630, 815);
    // Single centered button of the same dialog, and the strip only a two-button layout fills.
    public static final AreaData CONFIRMATION_DIALOG_CENTER_LABEL = region(240, 765, 480, 815);
    public static final AreaData CONFIRMATION_DIALOG_RIGHT_EDGE = region(510, 765, 630, 815);
    // Shield replace Confirmation on 2027-01-01: Cancel orange (49,814)-(348,890),
    // Confirm blue (366,812)-(674,898). Shield Time Remaining sits on the green bar.
    public static final AreaData CITY_SHIELD_REPLACE_CONFIRM = region(366, 812, 674, 898);
    public static final AreaData CITY_SHIELD_REPLACE_CONFIRM_OCR = region(390, 820, 650, 890);
    public static final AreaData CITY_SHIELD_REPLACE_TIMER_OCR = region(200, 710, 560, 745);
    public static final AreaData CITY_SHIELD_REPLACE_CONFIRM_SEARCH = region(350, 800, 690, 910);
    public static final AreaData SURVIVOR_STATUS_FARM_NAME = region(140, 1023, 229, 1061);
    public static final AreaData SURVIVOR_STATUS_FARM_ENTRY = region(37, 1032, 124, 1118);
    public static final AreaData SURVIVOR_STATUS_FARM_GO = region(160, 936, 326, 985);
    public static final AreaData SURVIVOR_STATUS_FARM_UNFOCUS = region(600, 804, 703, 884);

    // These compact zones contain the reward indicator after the City building navigation.
    // The rocking icon centers between x=357 and x=366; a box ending at x=391 clipped it.
    public static final AreaData BAKERY_REWARD_ICON_SEARCH = region(300, 455, 430, 555);
    public static final AreaData FARM_REWARD_ICON_SEARCH = region(272, 474, 351, 548);
    public static final AreaData BUILDING_DAILY_REWARD_OVERLAY_EXIT = region(110, 1046, 673, 1252);

    // The Farm stands left of and below the Bakery, partly off screen in the Bakery view.
    public static final AreaData FARM_BUILDING_ANCHOR_SEARCH = region(0, 150, 720, 1100);
    public static final AreaData FARM_REWARD_VISIBLE_AREA = region(40, 200, 600, 1000);
    public static final PointData FARM_PAN_FROM = point(250, 800);

    // The Next Supply countdown fills the grey button; a tighter box clipped its first digit.
    public static final AreaData TREK_SUPPLIES_TIMER_OCR_AREA = region(515, 585, 640, 622);
    public static final AreaData TREK_SUPPLIES_NEXT_LABEL_OCR_AREA = region(505, 540, 650, 572);

    // The cooldown stays in the top banner while Intel markers remain, then moves to the center
    // after every completed Intel reward has been claimed.
    public static final AreaData INTEL_COOLDOWN_WITH_MARKERS_OCR_AREA = region(378, 103, 508, 146);
    public static final AreaData INTEL_COOLDOWN_EMPTY_MAP_OCR_AREA    = region(378, 580, 530, 640);
    // Dual bottom controls on the modern Intel map: Execute All (left, blue→grey) and Claim All (right).
    // Claim All search stays wide enough for older centered single-button Intel layouts.
    public static final AreaData INTEL_EXECUTE_ALL_AREA               = region(15, 1090, 355, 1250);
    public static final AreaData INTEL_CLAIM_ALL_AREA                 = region(180, 1050, 710, 1250);
    // The right-hand Claim All fill. Grey means the count is zero and the button stays visible.
    public static final AreaData INTEL_CLAIM_BUTTON_FILL             = region(390, 1140, 660, 1235);
    // Accounts without Execute All show one wide Claim All in the middle (furnace 16, 2026-12-29).
    public static final AreaData INTEL_CLAIM_WIDE_BUTTON_FILL        = region(215, 1165, 505, 1240);

    // Furnace detail entry, distinct from the final building confirmation dialog.
    // Idle orange-Upgrade layouts put the title near y=706. Busy "Upgrading"
    // panels put the same title near y=510, so the search starts at y=450.
    public static final AreaData FURNACE_PANEL_TITLE = region(0, 450, 245, 760);
    public static final AreaData FURNACE_PANEL_UPGRADE = region(475, 650, 715, 760);

    // ── side panel navigation ────────────────────────────────────────

    // The collapsed panel exposes only a thin handle at the left edge. A trigger tap is allowed only
    // after the caller has proved that no selected tab is visible, and the result is then verified.
    // Keep the trigger inside the thin arrow that remains exposed beside an expanded World march
    // panel, but away from the absolute display edge where MuMu can discard an otherwise valid tap.
    // When the Marching queue is expanded it can cover Quick Access and this handle; collapse first.
    public static final AreaData LEFT_MENU_TRIGGER        = region(6, 546, 16, 554);
    public static final AreaData MARCH_PANEL_HEADER_AREA  = region(15, 300, 300, 370);
    // "Marching N/N" row of the World march panel in December 2026 frames. The panel is
    // translucent, so header and caret templates score about 30%; read this band instead.
    public static final AreaData MARCH_PANEL_COUNT_ROW    = region(40, 222, 270, 254);
    public static final AreaData MARCH_PANEL_COLLAPSE_AREA = region(18, 305, 80, 355);
    public static final AreaData LEFT_MENU_CITY_TAB       = region(9, 246, 146, 293);
    public static final AreaData LEFT_MENU_WILDERNESS_TAB = region(155, 246, 293, 293);
    public static final AreaData LEFT_MENU_DAILY_TAB      = region(302, 246, 438, 293);
    public static final AreaData LEFT_MENU_CLOSE          = region(450, 510, 482, 594);

    // Interior samples intentionally avoid rounded borders. The selected tab is substantially
    // brighter than both unselected tabs in every supplied post-update frame.
    private static final AreaData LEFT_MENU_CITY_TAB_SAMPLE       = region(20, 252, 135, 288);
    private static final AreaData LEFT_MENU_WILDERNESS_TAB_SAMPLE = region(165, 252, 286, 288);
    private static final AreaData LEFT_MENU_DAILY_TAB_SAMPLE      = region(310, 252, 430, 288);

    public static final AreaData SIDEBAR_CONTENT = region(10, 300, 440, 880);
    public static final AreaData SIDEBAR_ROW_ICON_COLUMN = region(15, 300, 80, 880);
    /** The Arena row title is centered at x=223, 15px above its icon. */
    public static final AreaData SIDEBAR_ARENA_TITLE_COLUMN = region(170, 300, 276, 880);
    // Building Queue rows at the top of an unscrolled City sidebar: the title
    // ("Infantry Camp Upgrading") sits above the countdown bar.
    public static final AreaData BUILDING_QUEUE_1_TITLE = region(95, 343, 358, 372);
    public static final AreaData BUILDING_QUEUE_1_TIMER = region(95, 370, 358, 407);
    public static final AreaData BUILDING_QUEUE_2_TITLE = region(95, 416, 358, 445);
    public static final AreaData BUILDING_QUEUE_2_TIMER = region(95, 443, 358, 480);
    public static final PointData SIDEBAR_RESET_FROM = point(360, 350);
    public static final PointData SIDEBAR_RESET_TO = point(360, 820);
    public static final PointData SIDEBAR_SCROLL_FROM = point(360, 800);
    public static final PointData SIDEBAR_SCROLL_TO = point(360, 350);
    public static final PointData SIDEBAR_SCROLL_TOWARD_BOTTOM_FROM = point(360, 720);
    public static final PointData SIDEBAR_SCROLL_TOWARD_BOTTOM_TO = point(360, 600);

    public static AreaData sidebarTab(SidebarSection section) {
        return switch (section) {
            case CITY -> LEFT_MENU_CITY_TAB;
            case WILDERNESS -> LEFT_MENU_WILDERNESS_TAB;
            case DAILY -> LEFT_MENU_DAILY_TAB;
        };
    }

    public static AreaData sidebarTabSample(SidebarSection section) {
        return switch (section) {
            case CITY -> LEFT_MENU_CITY_TAB_SAMPLE;
            case WILDERNESS -> LEFT_MENU_WILDERNESS_TAB_SAMPLE;
            case DAILY -> LEFT_MENU_DAILY_TAB_SAMPLE;
        };
    }

    // ── shop footer navigation ──────────────────────────────────────

    public static final int SHOP_TAB_VISIBLE_COUNT = 3;
    private static final int SHOP_TAB_LEFT = 2;
    private static final int SHOP_TAB_TOP = 1208;
    private static final int SHOP_TAB_WIDTH = 189;
    private static final int SHOP_TAB_HEIGHT = 65;
    private static final int SHOP_TAB_PITCH = 198;
    private static final int SHOP_TAB_TAP_MARGIN = 10;
    private static final int SHOP_VIEWPORT_WIDTH = 720;

    public static final AreaData SHOP_FOOTER = region(0, 1200, SHOP_VIEWPORT_WIDTH, 1280);
    public static final AreaData SHOP_LEFTMOST_TAB_OCR_AREA =
            region(SHOP_TAB_LEFT, SHOP_TAB_TOP,
                    SHOP_TAB_LEFT + SHOP_TAB_WIDTH, SHOP_TAB_TOP + SHOP_TAB_HEIGHT);
    public static final AreaData SHOP_RIGHTMOST_TAB_OCR_AREA =
            region(SHOP_VIEWPORT_WIDTH - SHOP_TAB_LEFT - SHOP_TAB_WIDTH, SHOP_TAB_TOP,
                    SHOP_VIEWPORT_WIDTH - SHOP_TAB_LEFT, SHOP_TAB_TOP + SHOP_TAB_HEIGHT);

    public static AreaData shopTabTapArea(int visibleSlot) {
        if (visibleSlot < 0 || visibleSlot >= SHOP_TAB_VISIBLE_COUNT) {
            throw new IllegalArgumentException("Shop tab slot must be between 0 and 2");
        }
        int left = SHOP_TAB_LEFT + visibleSlot * SHOP_TAB_PITCH;
        return insetShopTabArea(left);
    }

    public static AreaData shopTabTapAreaFromRight(int visibleSlotFromRight) {
        if (visibleSlotFromRight < 0 || visibleSlotFromRight >= SHOP_TAB_VISIBLE_COUNT) {
            throw new IllegalArgumentException("Shop tab slot from right must be between 0 and 2");
        }
        int rightmostLeft = SHOP_VIEWPORT_WIDTH - SHOP_TAB_LEFT - SHOP_TAB_WIDTH;
        int left = rightmostLeft - visibleSlotFromRight * SHOP_TAB_PITCH;
        return insetShopTabArea(left);
    }

    private static AreaData insetShopTabArea(int left) {
        return region(
                left + SHOP_TAB_TAP_MARGIN,
                SHOP_TAB_TOP + SHOP_TAB_TAP_MARGIN,
                left + SHOP_TAB_WIDTH - SHOP_TAB_TAP_MARGIN,
                SHOP_TAB_TOP + SHOP_TAB_HEIGHT - SHOP_TAB_TAP_MARGIN);
    }

    // ── march slot grid (top-left / bottom-right, slot 6→1) ─────────

    public static final PointData[] MARCH_SLOTS_TOP_LEFT = {
            point(189, 740), point(189, 667), point(189, 594),
            point(189, 521), point(189, 448), point(189, 375)
    };

    public static final PointData[] MARCH_SLOTS_BOTTOM_RIGHT = {
            point(258, 768), point(258, 695), point(258, 622),
            point(258, 549), point(258, 476), point(258, 403)
    };

    // ── wilderness March Queue rows (index 0 → queue 1, top) ─────────
    //
    // Each row carries an activity icon on the left and, below its title, a status line holding
    // either a word ("Idle"/"Unlock"/"Unavailable") or a countdown. Stationed troops show no status
    // line at all. The timer window matches the geometry GatherRoutine has been reading for a while.

    private static final int[] MARCH_QUEUE_ROW_Y = { 375, 448, 521, 594, 667, 740 };

    public static final AreaData[] MARCH_QUEUE_STATUS = marchQueueRows(150, 0, 300, 28);
    // The day prefix sits above the HH:mm:ss digits. A window that starts at the
    // digits reads "1d 03:49:49" as "1403:49:49".
    public static final AreaData[] MARCH_QUEUE_TIMER  = marchQueueRows(155, -4, 290, 24);
    public static final AreaData[] MARCH_QUEUE_TITLE  = marchQueueRows(70, -29, 340, -1);
    // padded past the 46x46 icon so template matching has room to slide
    public static final AreaData[] MARCH_QUEUE_ICON   = marchQueueRows(18, -27, 72, 27);

    private static AreaData[] marchQueueRows(int x1, int offsetY1, int x2, int offsetY2) {
        AreaData[] rows = new AreaData[MARCH_QUEUE_ROW_Y.length];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = region(x1, MARCH_QUEUE_ROW_Y[i] + offsetY1, x2, MARCH_QUEUE_ROW_Y[i] + offsetY2);
        }
        return rows;
    }

    // ── alliance war controls ────────────────────────────────────────

    public static final AreaData BOTTOM_MENU_ALLIANCE_BUTTON       = region(493, 1187, 561, 1240);
    public static final AreaData ALLIANCE_WAR_RALLY_TAB            = region(81, 114, 195, 152);
    public static final AreaData ALLIANCE_AUTOJOIN_MENU_BUTTON     = region(260, 1200, 450, 1240);
    public static final AreaData ALLIANCE_AUTOJOIN_DISABLE_BUTTON  = region(120, 1069, 249, 1122);

    // ── rally flag & deployment ──────────────────────────────────────

    // The whole flag tab strip. Slot centres drift a few pixels between profiles, so padlocks are
    // located across the strip and mapped to the nearest slot rather than searched slot by slot.
    public static final AreaData RALLY_FLAG_BAR         = region(0, 88, 700, 158);
    // Equalize sits in the bottom button bar, but its x shifts once a profile unlocks the Balance
    // button beside it, so it is matched inside the bar rather than tapped at a fixed point.
    // Widen past 460 so Balance-unlocked layouts still keep Equalize in the search ROI.
    public static final AreaData RALLY_BOTTOM_BUTTON_BAR      = region(0, 1130, 560, 1279);
    public static final AreaData RALLY_TROOP_TRAINING_AREA    = region(190, 900, 530, 1060);
    public static final AreaData RALLY_MARCH_QUEUE_FULL_AREA  = region(220, 300, 500, 380);
    public static final PointData RALLY_MARCH_QUEUE_FULL_CLOSE = point(640, 338);
    // Body of the "Other Troops are marching toward the same target" confirmation.
    public static final AreaData SAME_TARGET_DIALOG_AREA      = region(60, 555, 680, 650);

    // ── Hold-a-rally preparation time ────────────────────────────────
    //
    // The dialog keeps whatever preparation time was last picked in game and the bot never sets it,
    // so the ticked option is read per rally. Only a green tick marks the active option.

    public static final int[] RALLY_SET_TIME_MINUTES = { 3, 5, 10, 15 };
    public static final AreaData[] RALLY_SET_TIME_CHECKBOXES = {
            region(110, 592, 152, 634), region(375, 592, 417, 634),
            region(110, 670, 152, 712), region(375, 670, 417, 712)
    };

    // Polar Terror search panel: the level number sits in the pill right of the slider, not on the
    // slider bar itself.
    public static final AreaData POLAR_LEVEL_DISPLAY = region(565, 1030, 665, 1078);
    public static final AreaData POLAR_SEARCH_BUTTON = region(301, 1200, 412, 1229);
    // Without Expert Bonus, Special Rewards is the first section in the initial Reward Details viewport.
    public static final AreaData POLAR_SPECIAL_REWARDS_WITHOUT_EXPERT_HEADER = region(35, 510, 685, 565);
    // When Expert Bonus is active, the Reward Details dialog initially presents both headers here.
    public static final AreaData POLAR_EXPERT_BONUS_HEADER = region(35, 510, 685, 565);
    public static final AreaData POLAR_SPECIAL_REWARDS_WITH_EXPERT_HEADER = region(35, 800, 685, 860);
    public static final PointData POLAR_REWARD_DETAILS_CLOSE = point(665, 195);

    public static final AreaData HOME_MAIL_ICON = region(600, 1000, 715, 1100);

    // ── stamina "Obtain more" dialog ─────────────────────────────────
    //
    // Reachable both from a red deploy cost and straight from the profile stamina bar.

    public static final AreaData STAMINA_DIALOG_CURRENT     = region(340, 248, 470, 292);
    public static final AreaData STAMINA_DIALOG_ITEM_COUNT  = region(116, 535, 154, 570);
    public static final AreaData STAMINA_DIALOG_USE_BUTTON  = region(490, 480, 670, 565);
    public static final PointData STAMINA_DIALOG_CLOSE      = point(665, 135);
    // Includes the complete first digit. Starting at x=510 clipped its left half on the Intel
    // formation layout, turning "00:00:15" into the valid but false ten-hour value "10:00:15".
    public static final AreaData TRAVEL_TIME_OCR_AREA   = region(500, 1134, 622, 1162);

    // ── character identity ───────────────────────────────────────────
    // Measured on a 720x1280 Chief Profile name plate. The name glyphs run about
    // y=849-868 and x=301-533, clear of the avatar on the left and the edit icon
    // near x=626. The previous name box ended at y=860 and cut off the letters.
    // The ID row runs about y=901-927 out to x=488. Ending the ID box at x=430
    // dropped the last digits and read a different number. A fallback name box
    // sits slightly higher when the primary strip still OCR's `ID …`.
    public static final AreaData CHARACTER_NAME_OCR_AREA = region(280, 840, 560, 878);
    public static final AreaData CHARACTER_NAME_OCR_FALLBACK_AREA = region(280, 820, 560, 860);
    public static final AreaData CHARACTER_ID_OCR_AREA   = region(250, 888, 510, 936);

    public static final AreaData PROFILE_SETTINGS_BUTTON_AREA =
            region(500, 1120, 720, 1260);
    public static final AreaData PROFILE_SETTINGS_SWITCH_CHARACTER_BUTTON_AREA =
            region(30, 280, 340, 380);
    public static final AreaData PROFILE_SETTINGS_SWITCH_CHARACTER_CHARACTER_LIST_AREA =
            region(60, 380, 660, 1100);
    // Timed swipe inside the modal list. Instant default swipes are too fast for
    // the nested roster scroller, so callers must pass an explicit duration.
    public static final PointData CHARACTER_ROSTER_SCROLL_FROM = point(360, 980);
    public static final PointData CHARACTER_ROSTER_SCROLL_TO = point(360, 520);
    public static final AreaData PROFILE_SETTINGS_SWITCH_CHARACTER_PROMPT_BUTTON_AREA =
            region(50, 750, 670, 850);
    public static final AreaData PROFILE_SETTINGS_SWITCH_CHARACTER_CONFIRM_DIALOG_NAME_OCR_AREA =
            region(170, 650, 550, 700);

    // Name line above the furnace badge on the character roster.
    // Measured 30 Nov 2026 on emulator 18, furnace anchor y=682:
    // a clean "[REX]Lil Mike" read used (212,629)-(398,665). The old box
    // (210,622)-(500,672) included the checkmark and the furnace label,
    // which glued the tag into the name ("jiREXILi Mike", "iREXIL Mike").
    public static final int CHARACTER_NAME_ABOVE_FURNACE_TOP_OFFSET_Y    = 56;
    public static final int CHARACTER_NAME_ABOVE_FURNACE_BOTTOM_OFFSET_Y = 18;
    public static final int CHARACTER_NAME_ABOVE_FURNACE_X_START          = 210;
    public static final int CHARACTER_NAME_ABOVE_FURNACE_X_END            = 400;

    // Server # header sits above the character card. Shared-state siblings
    // reuse one header above the first card, so the search walks upward
    // from the furnace until "Server #NNNN" is readable.
    public static final int CHARACTER_ROSTER_SERVER_X_START = 70;
    public static final int CHARACTER_ROSTER_SERVER_X_END = 360;
    public static final int CHARACTER_ROSTER_SERVER_BAND_HEIGHT = 36;
    public static final int CHARACTER_ROSTER_SERVER_SEARCH_MIN_OFFSET_Y = 90;
    public static final int CHARACTER_ROSTER_SERVER_SEARCH_MAX_OFFSET_Y = 340;
    public static final int CHARACTER_ROSTER_SERVER_SEARCH_STEP_Y = 30;

    // After the City sidebar lands on War Academy, the Research Center sits up
    // and to the left. Live MainA tap on 2027-01-01 at (180, 280) selected it.
    public static final AreaData RESEARCH_CENTER_BESIDE_WAR_ACADEMY = region(160, 260, 200, 300);
    public static final AreaData WAR_ACADEMY_REDEEM = region(590, 120, 680, 210);
}

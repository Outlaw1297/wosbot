package dev.frostguard.tasks.economy;

import java.io.IOException;
import java.time.LocalDateTime;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.ShopTab;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.ocr.OcrException;

/** Weekly Labyrinth Shop purchases, see {@link LabyrinthShopItem} for the list. */
public class LabyrinthShopRoutine extends DelayedTask {

    static final AreaData SHOP_BALANCE = area(586, 24, 674, 62);
    static final AreaData DIALOG_TITLE = area(185, 494, 640, 532);
    static final AreaData DIALOG_TOTAL = area(328, 808, 436, 850);
    static final AreaData SHELF = area(0, 180, 720, 1195);

    private static final PointData RAISE_BY_ONE = new PointData(412, 703);
    private static final PointData RAISE_TO_MAXIMUM = new PointData(612, 703);
    private static final PointData PAY = new PointData(360, 829);
    private static final PointData SHELF_LOW = new PointData(250, 1025);
    private static final PointData SHELF_HIGH = new PointData(250, 600);

    /** Card price and Sold out label sit this far below the icon. */
    private static final int PRICE_BELOW_ICON = 138;
    private static final int PRICE_HALF_WIDTH = 100;
    private static final int PRICE_HALF_HEIGHT = 32;
    private static final int LOWEST_TAPPABLE_PRICE = 1160;
    static final int MATCH_THRESHOLD = 90;

    private static final long PAGE_SETTLE_MS = 1_500;
    private static final long TAP_SETTLE_MS = 400;
    private static final int SWIPE_DURATION_MS = 900;
    private static final String PURCHASES = "Labyrinth Shop Purchases";

    private boolean lastVisitUnverified;

    public LabyrinthShopRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {
        boolean opened = openLabyrinthShop();
        finish(opened ? LabyrinthShopVisit.run(new ScreenHost())
                : new LabyrinthShopVisit.Result(LabyrinthShopVisit.Outcome.UNVERIFIED,
                        "Labyrinth Shop did not open"));
        if (opened) {
            leaveShop();
        }
    }

    boolean openLabyrinthShop() {
        if (!navigationHelper.navigateToShop(ShopTab.LABYRINTH_SHOP)) {
            return false;
        }
        sleepTask(PAGE_SETTLE_MS);
        return isLabyrinthShopSelected();
    }

    void finish(LabyrinthShopVisit.Result result) {
        boolean unverified = result.outcome() == LabyrinthShopVisit.Outcome.UNVERIFIED;
        LocalDateTime next = LabyrinthShopVisit.nextVisit(result.outcome(), LocalDateTime.now(),
                GameTimeUtils.dailyResetTime(), GameTimeUtils.nextWeekStart(),
                unverified && lastVisitUnverified);
        lastVisitUnverified = unverified;
        String message = "Labyrinth Shop: " + result.reason() + ". Next check at "
                + next.format(DATETIME_FORMATTER);
        if (unverified || result.outcome() == LabyrinthShopVisit.Outcome.ITEM_MISSING) {
            logWarning(message + "; " + snapshot(unverified ? "unverified" : "item-missing") + ".");
        } else {
            logInfo(message + ".");
        }
        reschedule(next);
    }

    /** The first Back closes a Buy dialog that was left open for the diagnostic frame. */
    private void leaveShop() {
        pressBack();
        sleepTask(PAGE_SETTLE_MS);
        if (isLabyrinthShopSelected()) {
            pressBack();
        }
    }

    String snapshot(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "labyrinthshop", type, profile);
    }

    private boolean isLabyrinthShopSelected() {
        return templateSearchHelper.locatePattern(
                TemplatesEnum.SHOP_LABYRINTH_TAB_SELECTED, search(CommonGameAreas.SHOP_FOOTER)).isFound();
    }

    private static SearchConfig search(AreaData area) {
        return SearchConfig.builder()
                .withMaxAttempts(1)
                .withThreshold(MATCH_THRESHOLD)
                .withArea(area)
                .build();
    }

    static AreaData priceArea(PointData icon) {
        int y = icon.getY() + PRICE_BELOW_ICON;
        return area(icon.getX() - PRICE_HALF_WIDTH, y - PRICE_HALF_HEIGHT,
                icon.getX() + PRICE_HALF_WIDTH, y + PRICE_HALF_HEIGHT);
    }

    static Integer parseAmount(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("[,.\\s]", "");
        return digits.matches("\\d{1,9}") ? Integer.valueOf(digits) : null;
    }

    private static AreaData area(int left, int top, int right, int bottom) {
        return new AreaData(new PointData(Math.max(0, left), top), new PointData(right, bottom));
    }

    private final class ScreenHost implements LabyrinthShopVisit.Host {

        private boolean scrolled;

        @Override
        public LabyrinthShopVisit.Card findCard(LabyrinthShopItem item) {
            LabyrinthShopVisit.Card card = visibleCard(item);
            for (int swipe = 0; card == null && swipe < 2; swipe++) {
                emuManager.swipeScreen(EMULATOR_NUMBER, scrolled ? SHELF_HIGH : SHELF_LOW,
                        scrolled ? SHELF_LOW : SHELF_HIGH, SWIPE_DURATION_MS);
                scrolled = !scrolled;
                sleepTask(PAGE_SETTLE_MS);
                card = visibleCard(item);
            }
            return card;
        }

        private LabyrinthShopVisit.Card visibleCard(LabyrinthShopItem item) {
            // A sold-out card keeps its icon in grey, so the icon is matched without color.
            ImageSearchResultData icon = templateSearchHelper.locatePatternMono(item.icon(), search(SHELF));
            if (!icon.isFound() || icon.getY() + PRICE_BELOW_ICON > LOWEST_TAPPABLE_PRICE) {
                return null;
            }
            boolean soldOut = templateSearchHelper.locatePattern(TemplatesEnum.MYSTERY_SHOP_SOLD_OUT,
                    search(priceArea(icon.getPoint()))).isFound();
            return new LabyrinthShopVisit.Card(icon.getPoint(), soldOut);
        }

        @Override
        public Integer readBalance() {
            return isLabyrinthShopSelected()
                    ? parseAmount(read(SHOP_BALANCE, CommonOCRSettings.WHITE_AMOUNT_SETTINGS))
                    : null;
        }

        @Override
        public void openBuyDialog(LabyrinthShopVisit.Card card) {
            tapNear(new PointData(card.icon().getX(), card.icon().getY() + PRICE_BELOW_ICON));
        }

        @Override
        public LabyrinthShopVisit.Dialog readBuyDialog() {
            return new LabyrinthShopVisit.Dialog(
                    read(DIALOG_TITLE, CommonOCRSettings.BUTTON_LABEL_SETTINGS),
                    parseAmount(read(DIALOG_TOTAL, CommonOCRSettings.WHITE_AMOUNT_SETTINGS)));
        }

        private String read(AreaData area, OcrSettingsData settings) {
            try {
                String text = emuManager.readText(
                        EMULATOR_NUMBER, area.topLeft(), area.bottomRight(), settings);
                return text == null ? "" : text.trim();
            } catch (IOException | OcrException exception) {
                logWarning("Labyrinth Shop text could not be read: " + exception.getMessage());
                return "";
            }
        }

        @Override
        public void raiseToMaximum() {
            tapNear(RAISE_TO_MAXIMUM);
        }

        @Override
        public void raiseByOne() {
            tapNear(RAISE_BY_ONE);
            sleepTask(TAP_SETTLE_MS);
        }

        @Override
        public void pay() {
            tapNear(PAY);
        }

        @Override
        public void sleep(long millis) {
            sleepTask(millis);
        }

        @Override
        public void info(String message) {
            logInfo(message);
        }

        @Override
        public void bought(LabyrinthShopItem item, int quantity) {
            StatisticsService.obtain().addToCounter(profile, PURCHASES, quantity);
        }
    }
}

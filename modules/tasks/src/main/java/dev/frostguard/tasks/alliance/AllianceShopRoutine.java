package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.AllianceShopItemEnum;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.*;
import dev.frostguard.engine.config.PriorityConfigResolver;
import dev.frostguard.engine.helper.NavigationHelper;
import dev.frostguard.engine.helper.SettledFrameScope;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.vision.convert.RegexNumberParser;
import java.awt.*;
import java.util.List;
import java.util.regex.Pattern;
import static dev.frostguard.api.configs.TemplatesEnum.*;

public class AllianceShopRoutine extends DelayedTask {

private static final PointData SHOP_DETAILS_TOP_LEFT_VALUE = new PointData(580, 30);

private static final PointData SHOP_DETAILS_BOTTOM_RIGHT_VALUE = new PointData(670, 50);

private static final PointData COINS_TOP_LEFT_VALUE = new PointData(272, 257);

private static final PointData COINS_BOTTOM_RIGHT_VALUE = new PointData(443, 285);

private static final PointData CLOSE_TOP_LEFT_VALUE = new PointData(270, 30);

private static final PointData CLOSE_BOTTOM_RIGHT_VALUE = new PointData(280, 80);

private static final PointData MAX_BUTTON_TOP_LEFT_LIMIT = new PointData(596, 690);

private static final PointData MAX_BUTTON_BOTTOM_RIGHT_LIMIT = new PointData(626, 717);

private static final PointData PLUS_BUTTON_TOP_LEFT_VALUE = new PointData(397, 691);

private static final PointData PLUS_BUTTON_BOTTOM_RIGHT_VALUE = new PointData(425, 716);

private static final PointData CONFIRM_BUTTON_TOP_LEFT_VALUE = new PointData(330, 815);

private static final PointData CONFIRM_BUTTON_BOTTOM_RIGHT_VALUE = new PointData(420, 840);

private static final PointData WEEKLY_TAB_TOP_LEFT_VALUE = new PointData(450, 1233);

private static final PointData WEEKLY_TAB_BOTTOM_RIGHT_VALUE = new PointData(590, 1263);

private static final PointData DAILY_TAB_TOP_LEFT_VALUE = new PointData(150, 1233);

private static final PointData DAILY_TAB_BOTTOM_RIGHT_VALUE = new PointData(290, 1263);

private static final int PRICE_OFFSET_X_VALUE = 54;

private static final int PRICE_OFFSET_Y_VALUE = 210;

private static final int PRICE_WIDTH_VALUE = 158;

private static final int PRICE_HEIGHT_VALUE = 48;

private static final int QUANTITY_OFFSET_X_VALUE = 65;

private static final int QUANTITY_OFFSET_Y_VALUE = 165;

private static final int QUANTITY_WIDTH_VALUE = 100;

private static final int QUANTITY_HEIGHT_VALUE = 35;

private static final int DISCOUNT_TOLERANCE_VALUE = 4;

private static final int RETRIES_SOLD_OUT_VALUE = 1;

private static final int RETRIES_ITEM_SEARCH_VALUE = 1;

private static final int RETRIES_OCR_VALUE = 5;

// Card price and quantity must read the same twice in a row. Right after a
// purchase, a card read once returned 900 and 1 for a 20,000 card with 9 left.
private static final int AGREED_CARD_READS_VALUE = 10;

private static final long AGREED_CARD_READ_PAUSE_MS = 500L;

// The deepest badge seen live is -85%; a cheaper reading is a misread that
// would size the purchase past the coin reserve.
static final int MAX_PLAUSIBLE_DISCOUNT_PERCENT = 90;

private Integer currentCoins;

private Integer minCoins;

private Integer minDiscountPercent;

private boolean expertUnlocked;

private boolean anyPriorityIdentified;

private int gridShift;

public AllianceShopRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
        this.recurring = false;
    }

@Override
    protected void execute() {
        hydrateConfiguration();

        if (!reachShopAndReadCoins()) {
            setRecurring(false);
            return;
        }

        if (!validateMinimumCoinsFlow()) {
            logInfo(routineLogAllianceShopLine("Current coins below minimum threshold. Task ending."));
            setRecurring(false);
            return;
        }

        List<PriorityItemData> enabledPriorities = hydrateEnabledPriorities();
        if (enabledPriorities.isEmpty()) {
            logWarning(routineLogAllianceShopLine("Zero enabled purchase priorities configured. Please enable items in the Alliance Shop ocrPreset."));
            setRecurring(false);
            return;
        }

        logPrioritiesFlow(enabledPriorities);
        detectExpertUnlockFlow();
        handlePurchases(enabledPriorities);
        if (!anyPriorityIdentified) {
            // Every card miss used to log at INFO, which hid two weeks of zero purchases.
            logWarning(routineLogAllianceShopLine("None of the " + enabledPriorities.size()
                    + " enabled priorities was identified on any card; item templates or the card grid"
                    + " may no longer match the shop. "
                    + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "no-item-identified", profile)));
        }

        setRecurring(false);

    }

@Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

@Override
    protected boolean consumesStamina() {
        return false;
    }

private enum BuyResult {

        PURCHASED,


        SOLD_OUT,


        INSUFFICIENT_DISCOUNT,


        CANT_AFFORD,


        NOT_IN_TAB,


        CARD_UNREAD,


        ERROR
    }

private static class PriceCheck {
        private final BuyResult outcome;
        private final int price;
        private final int availableQuantity;


        PriceCheck(BuyResult outcome, int price, int availableQuantity) {
            this.outcome = outcome;
            this.price = price;
            this.availableQuantity = availableQuantity;
        }


        boolean isValid() {
            return outcome == BuyResult.PURCHASED;
        }


        BuyResult getOutcome() {
            return outcome;
        }


        int getPrice() {
            return price;
        }


        int getAvailableQuantity() {
            return availableQuantity;
        }
    }

private String routineLogAllianceShopLine(String note) {
        return "AllianceShopRoutine | " + note;
    }

private boolean meetsDiscountThresholdFlow(AllianceShopItemEnum shopItem, int itemPrice) {
        int basePrice = shopItem.getBasePrice();
        if (basePrice <= itemPrice) {


            logInfo(routineLogAllianceShopLine("Item " + shopItem.getDisplayName() +
                    " has no discount (base: " + basePrice + ", current: " + itemPrice + ")"));
            return false;
        }

        double discountPercent = ((basePrice - itemPrice) / (double) basePrice) * 100;
        double minDiscountThreshold = minDiscountPercent - DISCOUNT_TOLERANCE_VALUE;

        logInfo(routineLogAllianceShopLine("Item base price: " + basePrice +
                ", current price: " + itemPrice +
                ", discount: " + String.format("%.2f", discountPercent) + "%"));

        if (discountPercent < minDiscountThreshold) {
            logInfo(routineLogAllianceShopLine("Discount insufficient (required: " + minDiscountThreshold + "%), skipping purchase"));
            return false;
        }

        return true;
    }

private AllianceShopItemEnum locateShopItemByIdentifier(String identifier) {
        try {
            return AllianceShopItemEnum.valueOf(identifier);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

private boolean hasReachedMinimumCoinsFlow() {
        return currentCoins < minCoins;
    }

private boolean validateMinimumCoinsFlow() {
        if (currentCoins < minCoins) {
            logInfo(routineLogAllianceShopLine("Current alliance coins (" + currentCoins +
                    ") are less than the minimum required (" + minCoins + "). Skipping purchases."));
            return false;
        }
        return true;
    }

private List<PriorityItemData> hydrateEnabledPriorities() {
        return PriorityConfigResolver.activeRankings(
                profile,
                ConfigurationKeyEnum.ALLIANCE_SHOP_PRIORITIES_STRING);
    }

private void detectExpertUnlockFlow() {
        ImageSearchResultData expertIcon = templateSearchHelper.locatePattern(
                TemplatesEnum.ALLIANCE_SHOP_EXPERT_ICON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(3)
                        .build());

        if (expertIcon.isFound()) {
            expertUnlocked = true;
            logInfo(routineLogAllianceShopLine("Expert unlocked detected in Alliance Shop. Adjusting item coordinates accordingly."));
        } else {
            logDebug(routineLogAllianceShopLine("Expert not unlocked. Using standard coordinates."));
        }
    }

private PriceCheck validateItemPriceFlow(int cardIndex, AllianceShopItemEnum shopItem) {
        Integer itemPrice = scanItemPrice(cardIndex, shopItem);

        if (itemPrice == null) {
            return new PriceCheck(BuyResult.CARD_UNREAD, 0, 0);
        }

        if (!meetsDiscountThresholdFlow(shopItem, itemPrice)) {
            return new PriceCheck(BuyResult.INSUFFICIENT_DISCOUNT, itemPrice, 0);
        }

        Integer availableQty = scanAvailableQuantity(cardIndex);
        if (availableQty == null) {
            logWarning(routineLogAllianceShopLine("Available quantity is unknown for " + shopItem.getDisplayName()
                    + "; skipping purchase. "
                    + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "quantity-ocr", profile)));
            return new PriceCheck(BuyResult.CARD_UNREAD, itemPrice, 0);
        }

        return new PriceCheck(BuyResult.PURCHASED, itemPrice, availableQty);
    }

private Integer scanAvailableQuantity(int cardIndex) {
        AreaData quantityArea = resolveQuantityArea(cardIndex);

        Integer availableQuantity = integerHelper.attemptAgreedRecognition(
                quantityArea,
                AGREED_CARD_READS_VALUE,
                AGREED_CARD_READ_PAUSE_MS,

                OcrSettingsData.assembler()
                        .charWhitelist("0123456789")
                        .setTextColor(Color.white)
                        .stripBackground(true)
                        .build(),
                text -> RegexNumberParser.conformsTo(text, Pattern.compile(".*?(\\d+).*")),
                text -> RegexNumberParser.extractByPattern(text, Pattern.compile(".*?(\\d+).*")),
                quantity -> quantity > 0);

        return availableQuantity;
    }

private boolean reachShopAndReadCoins() {
        logDebug(routineLogAllianceShopLine("Moving to Alliance Shop..."));

        // Shared navigation waits without running the Alliance Help injection,
        // which otherwise tapped through to Alliance Tech on the hub.
        if (!navigationHelper.navigateToAllianceMenu(NavigationHelper.AllianceMenu.SHOP)) {
            logInfo(routineLogAllianceShopLine("Alliance Shop button was not found; retrying from the home screen."));
            navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
            if (!navigationHelper.navigateToAllianceMenu(NavigationHelper.AllianceMenu.SHOP)) {
                logWarning(routineLogAllianceShopLine("Could not find Alliance Shop button. Task ending. "
                        + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "shop-button-missing", profile)));
                return false;
            }
        }

        if (!allianceShopScreenOpen()) {
            logInfo(routineLogAllianceShopLine("Alliance Shop did not open; tapping the hub Shop tile again."));
            ImageSearchResultData shopTile = templateSearchHelper.locatePattern(
                    ALLIANCE_SHOP_BUTTON,
                    SearchConfig.builder().withMaxAttempts(2).withDelay(300).build());
            if (shopTile.isFound()) {
                tapInside(shopTile, 1, 1000);
            } else if (!navigationHelper.navigateToAllianceMenu(NavigationHelper.AllianceMenu.SHOP)) {
                logWarning(routineLogAllianceShopLine("Alliance Shop screen was not confirmed. Task ending. "
                        + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "shop-unconfirmed", profile)));
                return false;
            }
            if (!allianceShopScreenOpen()) {
                logWarning(routineLogAllianceShopLine("Alliance Shop screen was not confirmed. Task ending. "
                        + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "shop-unconfirmed", profile)));
                return false;
            }
        }

        currentCoins = readCoinsFromShopDetails();
        if (currentCoins == null) {
            logInfo(routineLogAllianceShopLine("Alliance coins were unreadable; reopening the coin details."));
            currentCoins = readCoinsFromShopDetails(true);
        }

        if (currentCoins == null) {
            return false;
        }

        logInfo(routineLogAllianceShopLine("Current alliance coins: " + currentCoins + ". Minimum to save: " + minCoins));
        return true;
    }

private boolean managePurchaseOutcome(
            BuyResult outcome,
            AllianceShopItemEnum shopItem,
            AllianceShopItemEnum.Availability tab) {

        switch (outcome) {
            case PURCHASED:
                logDebug(routineLogAllianceShopLine("Successfully purchased item"));
                StatisticsService.obtain().addToCounter(profile, "Alliance Shop Purchases", 1);
                break;
            case CANT_AFFORD:
                logInfo(routineLogAllianceShopLine("Cannot afford item " + shopItem.getDisplayName() +
                        ". Stopping further purchases."));
                return false;

            case SOLD_OUT:
                logInfo(routineLogAllianceShopLine("Item " + shopItem.getDisplayName() + " is sold out in " + tab +
                        " tab. Continuing with next tab/priority."));
                break;
            case INSUFFICIENT_DISCOUNT:
                logInfo(routineLogAllianceShopLine("Item " + shopItem.getDisplayName() +
                        " does not meet discount threshold in " + tab +
                        " tab. Continuing."));
                break;
            case NOT_IN_TAB:
                logInfo(routineLogAllianceShopLine(shopItem.getDisplayName()
                        + " is not on the " + tab + " tab. Continuing."));
                break;
            case CARD_UNREAD:
                logInfo(routineLogAllianceShopLine("Skipping " + shopItem.getDisplayName() + " in " + tab
                        + " tab because its card could not be read. Continuing."));
                break;
            case ERROR:
            default:
                logWarning(routineLogAllianceShopLine("Unexpected error while attempting to purchase " +
                        shopItem.getDisplayName() + " in " + tab +
                        " tab. Stopping the purchase cycle."));
                return false;
        }

        return true;

    }

private void dismissPurchaseDialog() {
        tapInside(CLOSE_TOP_LEFT_VALUE, CLOSE_BOTTOM_RIGHT_VALUE, 3, 200);
    }

private void openUpPurchaseDialog(int cardIndex) {
        AreaData priceArea = resolvePriceArea(cardIndex);
        tapInside(priceArea.topLeft(), priceArea.bottomRight(), 1, 1500);
    }

private void hydrateConfiguration() {
        this.minCoins = profile.getConfig(
                ConfigurationKeyEnum.ALLIANCE_SHOP_MIN_COINS_INT,
                Integer.class);

        this.minDiscountPercent = profile.getConfig(
                ConfigurationKeyEnum.ALLIANCE_SHOP_MIN_PERCENTAGE_INT,
                Integer.class);


        this.expertUnlocked = false;
        this.anyPriorityIdentified = false;
        this.gridShift = 0;

        logDebug(routineLogAllianceShopLine(String.format(
                "Configuration loaded - Min coins: %d, Min discount: %d%%",
                minCoins, minDiscountPercent)));
    }

private AreaData resolveQuantityArea(int cardNumber) {
        return resolveCardArea(cardNumber, QUANTITY_OFFSET_X_VALUE, QUANTITY_OFFSET_Y_VALUE, QUANTITY_WIDTH_VALUE, QUANTITY_HEIGHT_VALUE);
    }

private TemplatesEnum resolveItemTemplate(AllianceShopItemEnum item) {
        return switch (item) {
            case VIP_XP_100, VIP_XP_10 -> ALLIANCE_SHOP_VIP_XP;
            case MARCH_RECALL -> ALLIANCE_SHOP_RECALL_MARCH;
            case ADVANCED_TELEPORT -> ALLIANCE_SHOP_ADVANCED_TELEPORT;
            case TERRITORY_TELEPORT -> ALLIANCE_SHOP_TERRITORY_TELEPORT;
            case TRANSFER_PASS -> ALLIANCE_SHOP_TRANSFER_PASS;
            case MYTHIC_HERO_SHARDS -> ALLIANCE_SHOP_MYTHIC_HERO_SHARD;
            case PET_CHEST -> ALLIANCE_SHOP_PET_CHEST;
            case PET_FOOD -> ALLIANCE_SHOP_PET_FOOD;
            case SCENE_FRAGMENTS -> ALLIANCE_SHOP_SCENE_FRAGMENT;
        };
    }

private void confirmPurchaseFlow() {
        tapInside(CONFIRM_BUTTON_TOP_LEFT_VALUE, CONFIRM_BUTTON_BOTTOM_RIGHT_VALUE, 1, 1000);
    }

private List<AllianceShopItemEnum.Availability> resolveTabsForItem(AllianceShopItemEnum item) {
        if (item.availability() == AllianceShopItemEnum.Availability.BOTH) {
            return List.of(AllianceShopItemEnum.Availability.WEEKLY, AllianceShopItemEnum.Availability.DAILY);
        }
        return List.of(item.availability());
    }

private boolean handlePriorityItem(AllianceShopItemEnum shopItem) {
        List<AllianceShopItemEnum.Availability> tabsToCheck = resolveTabsForItem(shopItem);

        for (AllianceShopItemEnum.Availability tab : tabsToCheck) {
            if (hasReachedMinimumCoinsFlow()) {
                logInfo(routineLogAllianceShopLine("Reached minimum coins threshold during multi-tab processing."));
                return true;

            }

            logInfo(routineLogAllianceShopLine("Inspecting " + shopItem.getDisplayName() + " in " + tab + " tab"));
            switchToTabFlow(tab);

            BuyResult outcome = handleItemInTab(shopItem, tab);

            if (!managePurchaseOutcome(outcome, shopItem, tab)) {


                return false;
            }
        }

        return true;
    }

private void logPrioritiesFlow(List<PriorityItemData> priorities) {
        logInfo(routineLogAllianceShopLine("Detected " + priorities.size() + " enabled purchase priorities:"));
        for (PriorityItemData priority : priorities) {
            logInfo(routineLogAllianceShopLine(" Priority " + priority.getPriority() + ": " +
                    priority.getName() + " (ID: " + priority.getIdentifier() + ")"));
        }
    }

static int computeBuyQtyFlow(int currentCoins, int minCoins, int itemPrice, int availableQuantity) {
        if (itemPrice <= 0) {
            return 0;
        }

        int affordable = (currentCoins - minCoins) / itemPrice;
        return Math.max(0, Math.min(availableQuantity, affordable));
    }

static boolean isPlausiblePrice(int basePrice, int price) {
        return price > 0 && price * 100L >= (long) basePrice * (100 - MAX_PLAUSIBLE_DISCOUNT_PERCENT);
    }

static boolean coinsConfirmPurchase(Integer observedCoins, int expectedCoins) {
        return observedCoins != null && observedCoins == expectedCoins;
    }

    private boolean allianceShopScreenOpen() {
        // The hub Shop tile stays visible when the tap never left Alliance.
        // Coin details sit at the shop header; the same tap on the hub opens Alliance info.
        return !templateSearchHelper.locatePattern(
                ALLIANCE_SHOP_BUTTON,
                SearchConfig.builder().withMaxAttempts(2).withDelay(300).build()).isFound();
    }

private Integer readCoinsFromShopDetails() {
        return readCoinsFromShopDetails(false);
    }

private Integer readCoinsFromShopDetails(boolean reportFailure) {
        logDebug(routineLogAllianceShopLine("Entering shop details to read coins..."));
        tapInside(SHOP_DETAILS_TOP_LEFT_VALUE, SHOP_DETAILS_BOTTOM_RIGHT_VALUE, 1, 1000);
        Integer coins = scanCurrentCoins();
        if (coins == null && reportFailure) {
            logWarning(routineLogAllianceShopLine("Could not read current alliance coins. Task ending. "
                    + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "coins-unread", profile)));
        }
        tapInside(CLOSE_TOP_LEFT_VALUE, CLOSE_BOTTOM_RIGHT_VALUE, 3, 200);
        return coins;
    }

private Integer scanCurrentCoins() {
        return integerHelper.attemptRecognition(
                COINS_TOP_LEFT_VALUE,
                COINS_BOTTOM_RIGHT_VALUE,
                RETRIES_OCR_VALUE,
                200L,

                OcrSettingsData.assembler()
                        .charWhitelist("0123456789")
                        .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                        .build(),
                text -> RegexNumberParser.conformsTo(text, Pattern.compile(".*?(\\d+).*")),
                text -> RegexNumberParser.extractByPattern(text, Pattern.compile(".*?(\\d+).*")));
    }

private AreaData resolvePriceArea(int cardNumber) {
        return resolveCardArea(cardNumber, PRICE_OFFSET_X_VALUE, PRICE_OFFSET_Y_VALUE, PRICE_WIDTH_VALUE, PRICE_HEIGHT_VALUE);
    }

private Integer resolveCardIndex(AllianceShopItemEnum item) {
        TemplatesEnum template = resolveItemTemplate(item);
        Integer hint = AllianceShopCardLocator.preferredCardHint(item);
        Integer foundIndex = seekForItemCard(item, template, hint);
        if (foundIndex != null) {
            anyPriorityIdentified = true;
        } else {
            logDebug(routineLogAllianceShopLine("No verified card for " + item.getDisplayName()
                    + " (template=" + template.name()
                    + (hint != null ? ", hint=" + hint : "")
                    + ")"));
        }
        return foundIndex;
    }

private void switchToTabFlow(AllianceShopItemEnum.Availability tab) {
        switch (tab) {
            case WEEKLY -> tapInside(WEEKLY_TAB_TOP_LEFT_VALUE, WEEKLY_TAB_BOTTOM_RIGHT_VALUE, 3, 200);
            case DAILY -> tapInside(DAILY_TAB_TOP_LEFT_VALUE, DAILY_TAB_BOTTOM_RIGHT_VALUE, 3, 200);
            case BOTH -> {


                logDebug(routineLogAllianceShopLine("Item available in both tabs"));
            }
        }
        sleepTask(1500);
        gridShift = AllianceShopPriceReader.gridShift(
                SettledFrameScope.currentOrCapture(emuManager, EMULATOR_NUMBER), expertUnlocked);
        if (gridShift != 0) {
            logDebug(routineLogAllianceShopLine("Shop grid is shifted " + gridShift + " px on the " + tab + " tab."));
        }
    }

private Integer seekForItemCard(
            AllianceShopItemEnum item,
            TemplatesEnum template,
            Integer preferredHint) {
        for (int cardIndex : AllianceShopCardLocator.cardSearchOrder(preferredHint, AllianceShopCardLocator.VISIBLE_CARDS)) {
            if (!cardMatchesTemplate(cardIndex, template)) {
                continue;
            }
            if (AllianceShopCardLocator.requiresVipDenomination(item)
                    && !vipDenominationConfirmed(cardIndex, item)) {
                logDebug(routineLogAllianceShopLine("VIP icon matched at card " + cardIndex
                        + " but denomination does not match " + item.getDisplayName()));
                continue;
            }
            logDebug(routineLogAllianceShopLine("Verified " + item.getDisplayName()
                    + " at card position " + cardIndex
                    + (preferredHint != null && preferredHint == cardIndex ? " (hint)" : "")));
            return cardIndex;
        }
        return null;
    }

private boolean cardMatchesTemplate(int cardIndex, TemplatesEnum template) {
        AreaData area = resolveItemArea(cardIndex);
        ImageSearchResultData searchResult = templateSearchHelper.locatePatternMultiScale(
                template,
                SearchConfig.builder()
                        .withMaxAttempts(RETRIES_ITEM_SEARCH_VALUE)
                        .withDelay(200L)
                        .withThreshold(AllianceShopCardLocator.ITEM_ICON_THRESHOLD)
                        .withArea(area)
                        .build());
        return searchResult.isFound();
    }

private boolean vipDenominationConfirmed(int cardIndex, AllianceShopItemEnum item) {
        Integer denomination = scanVipDenomination(cardIndex);
        return AllianceShopCardLocator.vipDenominationMatches(denomination, item);
    }

private Integer scanVipDenomination(int cardIndex) {
        AreaData denominationArea = AllianceShopCardLocator.shifted(
                AllianceShopCardLocator.vipDenominationArea(cardIndex, expertUnlocked), gridShift);

        boolean hundred = vipLabelPresent(ALLIANCE_SHOP_100_VIP_XP, denominationArea);
        boolean ten = !hundred && vipLabelPresent(ALLIANCE_SHOP_10_VIP_XP, denominationArea);
        return AllianceShopCardLocator.vipDenominationFromLabels(hundred, ten);
    }

private boolean vipLabelPresent(TemplatesEnum label, AreaData denominationArea) {
        return templateSearchHelper.locatePattern(
                label,
                SearchConfig.builder()
                        .withMaxAttempts(2)
                        .withDelay(200L)
                        .withThreshold(AllianceShopCardLocator.VIP_LABEL_THRESHOLD)
                        .withArea(denominationArea)
                        .build()).isFound();
    }

private AreaData resolveItemArea(int cardNumber) {
        return AllianceShopCardLocator.shifted(AllianceShopCardLocator.itemArea(cardNumber, expertUnlocked), gridShift);
    }

private AreaData resolveCardArea(int cardNumber, int offsetX, int offsetY, int width, int height) {
        return AllianceShopCardLocator.cardArea(cardNumber, expertUnlocked, offsetX, offsetY + gridShift, width, height);
    }

private boolean performPurchase(
            AllianceShopItemEnum shopItem,
            int itemPrice,
            int availableQuantity,
            int qty,
            int cardIndex) {

        logInfo(routineLogAllianceShopLine("Buying " + qty + " of " + shopItem.getDisplayName() +
                " (Price: " + itemPrice + ", Available: " + availableQuantity +
                ", Current Coins: " + currentCoins + ")"));

        openUpPurchaseDialog(cardIndex);
        chooseQuantity(qty);
        confirmPurchaseFlow();
        sleepTask(1000);
        dismissPurchaseDialog();
        sleepTask(500);
        Integer observedCoins = readCoinsFromShopDetails();
        int expectedCoins = currentCoins - qty * itemPrice;
        if (!coinsConfirmPurchase(observedCoins, expectedCoins)) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "allianceshop", "purchase-outcome", profile);
            logWarning(routineLogAllianceShopLine("Purchase outcome for " + shopItem.getDisplayName()
                    + " is unverified; expected coins=" + expectedCoins + ", observed=" + observedCoins
                    + ". Stopping purchases. " + snapshot));
            return false;
        }
        currentCoins = observedCoins;

        logInfo(routineLogAllianceShopLine("Purchase confirmed by coin balance: " + qty + " of " + shopItem.getDisplayName() +
                ". Remaining coins: " + currentCoins));
        return true;
    }

private void handlePurchases(List<PriorityItemData> enabledPriorities) {
        for (PriorityItemData priority : enabledPriorities) {
            if (hasReachedMinimumCoinsFlow()) {
                logInfo(routineLogAllianceShopLine("Reached minimum coins threshold. Stopping purchases."));
                return;
            }

            logInfo(routineLogAllianceShopLine("Processing priority " + priority.getPriority() + ": " + priority.getName()));

            AllianceShopItemEnum shopItem = locateShopItemByIdentifier(priority.getIdentifier());
            if (shopItem == null) {
                logWarning(routineLogAllianceShopLine("Could not find shop item for identifier: " + priority.getIdentifier()));
                continue;
            }

            if (!handlePriorityItem(shopItem)) {


                return;
            }

            logInfo(routineLogAllianceShopLine("Concluded processing all tabs for: " + shopItem.getDisplayName()));
        }
    }

private BuyResult handleItemInTab(AllianceShopItemEnum shopItem, AllianceShopItemEnum.Availability currentTab) {
        Integer cardIndex = resolveCardIndex(shopItem);
        AreaData cardCoords = cardIndex != null ? resolveItemArea(cardIndex) : null;

        if (cardCoords == null) {
            logInfo(routineLogAllianceShopLine(shopItem.getDisplayName()
                    + " is not on the " + currentTab + " tab."));
            return BuyResult.NOT_IN_TAB;
        }

        if (hasSoldOut(cardCoords, shopItem)) {
            return BuyResult.SOLD_OUT;
        }

        PriceCheck priceValidation = validateItemPriceFlow(cardIndex, shopItem);
        if (!priceValidation.isValid()) {
            return priceValidation.getOutcome();
        }

        int itemPrice = priceValidation.getPrice();
        int quantity = computeBuyQtyFlow(currentCoins, minCoins, itemPrice, priceValidation.getAvailableQuantity());

        if (quantity <= 0) {
            logInfo(routineLogAllianceShopLine("Cannot afford any more of item: " + shopItem.getDisplayName()));
            return BuyResult.CANT_AFFORD;
        }

        return performPurchase(shopItem, itemPrice, priceValidation.getAvailableQuantity(), quantity, cardIndex)
                ? BuyResult.PURCHASED : BuyResult.ERROR;
    }

private void chooseQuantity(int qty) {
        if (qty > 1) {
            tapInside(PLUS_BUTTON_TOP_LEFT_VALUE, PLUS_BUTTON_BOTTOM_RIGHT_VALUE, qty - 1, 300);
        }
    }

private Integer scanItemPrice(int cardIndex, AllianceShopItemEnum shopItem) {
        AreaData card = resolveItemArea(cardIndex);

        Integer itemPrice = AllianceShopPriceReader.agreed(attempt -> {
            if (attempt > 0) {
                sleepTask(AGREED_CARD_READ_PAUSE_MS);
            }
            RawImageData frame = SettledFrameScope.currentOrCapture(emuManager, EMULATOR_NUMBER);
            return AllianceShopPriceReader.read(frame, card);
        }, AGREED_CARD_READS_VALUE, price -> isPlausiblePrice(shopItem.getBasePrice(), price));

        if (itemPrice == null) {
            logWarning(routineLogAllianceShopLine("Could not read a stable, plausible price for item: "
                    + shopItem.getDisplayName()
                    + " on card " + cardIndex + ". "
                    + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "allianceshop", "price-unread", profile)));
        }

        return itemPrice;
    }

private boolean hasSoldOut(AreaData cardCoords, AllianceShopItemEnum shopItem) {
        ImageSearchResultData soldOutResult = templateSearchHelper.locatePattern(
                TemplatesEnum.ALLIANCE_SHOP_SOLD_OUT,
                SearchConfig.builder()
                        .withMaxAttempts(RETRIES_SOLD_OUT_VALUE)
                        .withDelay(100L)
                        .withArea(cardCoords)
                        .build());

        if (soldOutResult.isFound()) {
            logInfo(routineLogAllianceShopLine("Item " + shopItem.getDisplayName() + " is sold out"));
            return true;
        }
        return false;
    }
}

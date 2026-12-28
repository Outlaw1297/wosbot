package dev.frostguard.tasks.heroes;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.SettledFrameScope;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Claims the free Advanced and Epic hero recruitments and the Points Chest.
 * Advanced recruitment resets daily, so its timer is capped at game reset.
 * Epic recruitment follows its own cooldown.
 */
public class HeroRecruitmentRoutine extends DelayedTask {

    private static final int RETRY_MINUTES = 5;
    private static final int MAX_OCR_RETRIES = 3;
    private static final long OCR_RETRY_DELAY_MS = 200L;
    private static final int NAVIGATION_POLLS = 6;
    private static final long NAVIGATION_POLL_MS = 500L;
    private static final double FREE_BUTTON_THRESHOLD = 95;

    private static final PointData NAV_TAP_1_MIN = new PointData(160, 1190);
    private static final PointData NAV_TAP_1_MAX = new PointData(217, 1250);
    private static final PointData NAV_TAP_2_MIN = new PointData(400, 1190);
    private static final PointData NAV_TAP_2_MAX = new PointData(660, 1250);

    private static final Recruitment ADVANCED = new Recruitment("Advanced",
            AreaData.of(40, 800, 340, 900),
            AreaData.of(80, 827, 315, 875),
            AreaData.of(40, 770, 350, 810));
    // Measured 13 Nov 2026: (50, 1128)-(323, 1165) read "Next free: 1d 23:26:09".
    private static final Recruitment EPIC = new Recruitment("Epic",
            AreaData.of(40, 1160, 340, 1255),
            AreaData.of(70, 1180, 315, 1230),
            AreaData.of(50, 1120, 340, 1170));

    private static final AreaData POINTS_CHEST_BADGE = AreaData.of(630, 385, 705, 455);
    private static final PointData POINTS_CHEST_TAP = new PointData(645, 455);
    private static final int MIN_BADGE_PIXELS = 30;

    private static final OcrSettingsData COUNTDOWN_SETTINGS = OcrSettingsData.assembler()
            .charWhitelist("0123456789d")
            .build();

    public HeroRecruitmentRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    @Override
    protected void execute() {
        if (!navigateToHeroRecruitment()) {
            retryLater("Hero Recruitment screen did not open", "screen-missing");
            return;
        }
        if (!claimPointsChestIfActive()) {
            retryLater("Hero Recruitment screen did not return after the Points Chest", "points-chest-stuck");
            return;
        }

        LocalDateTime advancedTime = processRecruitment(ADVANCED);
        if (advancedTime != null) {
            LocalDateTime gameReset = GameTimeUtils.dailyResetTime();
            advancedTime = advancedTime.isAfter(gameReset) ? gameReset : advancedTime;
        }
        LocalDateTime epicTime = null;
        if (HeroRecruitmentScreen.isVisible(frame())) {
            epicTime = processRecruitment(EPIC);
        } else {
            logInfo("Skipping epic recruitment because the Hero Recruitment screen is not showing.");
        }

        LocalDateTime nextExecution = HeroRecruitmentNextRun.choose(advancedTime, epicTime, fallbackTime());
        if (advancedTime == null || epicTime == null) {
            logInfo("A recruitment timer is unknown; using a fallback retry.");
        }
        logInfo("Next hero recruitment check scheduled for: " + nextExecution.format(DATETIME_FORMATTER));
        reschedule(nextExecution);
    }

    private boolean navigateToHeroRecruitment() {
        logInfo("Navigating to hero recruitment interface");
        tapInside(NAV_TAP_1_MIN, NAV_TAP_1_MAX);
        sleepTask(NAVIGATION_POLL_MS);
        tapInside(NAV_TAP_2_MIN, NAV_TAP_2_MAX);
        for (int poll = 0; poll < NAVIGATION_POLLS; poll++) {
            sleepTask(NAVIGATION_POLL_MS);
            if (HeroRecruitmentScreen.isVisible(frame())) {
                return true;
            }
        }
        return false;
    }

    /** Returns the next availability, or null when it is unknown. */
    private LocalDateTime processRecruitment(Recruitment recruitment) {
        logInfo("Processing " + recruitment.name() + " recruitment");
        if (freeButtonVisible(recruitment)) {
            if (!claim(recruitment)) {
                return null;
            }
        } else {
            logInfo(recruitment.name() + " recruitment reward not available yet.");
            Duration countdown = readCountdown(recruitment);
            if (countdown != null) {
                return nextTime(recruitment, countdown);
            }
            // The Free button can still be fading in when the screen first appears.
            SettledFrameScope.invalidateCurrent();
            if (!HeroRecruitmentScreen.isVisible(frame()) || !freeButtonVisible(recruitment)) {
                reportUnknown(recruitment.name() + " recruitment shows neither a Free button nor a countdown",
                        "timer-missing");
                return null;
            }
            if (!claim(recruitment)) {
                return null;
            }
        }

        Duration countdown = readCountdown(recruitment);
        if (countdown == null) {
            reportUnknown(recruitment.name() + " recruitment countdown unreadable after claiming", "timer-missing");
            return null;
        }
        return nextTime(recruitment, countdown);
    }

    private boolean freeButtonVisible(Recruitment recruitment) {
        ImageSearchResultData free = emuManager.locatePattern(EMULATOR_NUMBER, frame(),
                TemplatesEnum.HERO_RECRUIT_CLAIM,
                recruitment.search().topLeft(), recruitment.search().bottomRight(), FREE_BUTTON_THRESHOLD);
        return free != null && free.isFound();
    }

    private boolean claim(Recruitment recruitment) {
        logInfo(recruitment.name() + " recruitment reward available. Claiming now.");
        tapInside(recruitment.claim());
        HeroRecruitmentReward.Outcome outcome = dismissReward();
        if (outcome == HeroRecruitmentReward.Outcome.RETURNED) {
            return true;
        }
        reportUnknown(recruitment.name() + " recruitment claim outcome unknown: " + outcome, "claim-unknown");
        return false;
    }

    private HeroRecruitmentReward.Outcome dismissReward() {
        HeroRecruitmentReward.Outcome outcome = HeroRecruitmentReward.dismiss(new HeroRecruitmentReward.Screen() {
            @Override
            public boolean recruitmentVisible() {
                return HeroRecruitmentScreen.isVisible(frame());
            }

            @Override
            public void pressBack() {
                HeroRecruitmentRoutine.this.pressBack();
            }

            @Override
            public void pause(long millis) {
                sleepTask(millis);
            }
        });
        logDebug("Recruitment reward dismissal: " + outcome);
        return outcome;
    }

    /** Returns false when the recruitment screen is no longer showing. */
    private boolean claimPointsChestIfActive() {
        int red;
        try {
            BufferedImage image = ImageConverter.toBufferedImage(frame());
            red = PixelStats.count(image, POINTS_CHEST_BADGE, rgb -> {
                int redChannel = (rgb >> 16) & 0xff;
                int green = (rgb >> 8) & 0xff;
                int blue = rgb & 0xff;
                return redChannel > 180 && redChannel > green + 60 && redChannel > blue + 60;
            });
        } catch (RuntimeException ex) {
            TaskControlSignals.rethrowControlSignal(ex);
            logInfo("Points chest could not be read.");
            return true;
        }
        if (red < MIN_BADGE_PIXELS) {
            logInfo("Points chest has no ready badge.");
            return true;
        }
        logInfo("Points chest is ready. Claiming it.");
        tapNear(POINTS_CHEST_TAP);
        HeroRecruitmentReward.Outcome outcome = dismissReward();
        if (outcome == HeroRecruitmentReward.Outcome.NOT_OPENED) {
            logInfo("Points chest did not open a rewards screen.");
        }
        return outcome != HeroRecruitmentReward.Outcome.STUCK;
    }

    private Duration readCountdown(Recruitment recruitment) {
        return durationHelper.attemptRecognition(
                recruitment.countdown(),
                MAX_OCR_RETRIES,
                OCR_RETRY_DELAY_MS,
                COUNTDOWN_SETTINGS,
                text -> HeroRecruitmentScreen.parseCountdown(text) != null,
                HeroRecruitmentScreen::parseCountdown);
    }

    private LocalDateTime nextTime(Recruitment recruitment, Duration countdown) {
        LocalDateTime next = LocalDateTime.now().plus(countdown);
        logInfo(recruitment.name() + " recruitment next time: " + next.format(DATETIME_FORMATTER));
        return next;
    }

    private RawImageData frame() {
        return SettledFrameScope.currentOrCapture(emuManager, EMULATOR_NUMBER);
    }

    private void reportUnknown(String message, String situation) {
        String snapshot = TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "herorecruitment",
                situation, frame(), profile);
        logWarning(message + ". " + snapshot);
    }

    private void retryLater(String message, String situation) {
        LocalDateTime next = fallbackTime();
        reportUnknown(message + "; retrying at " + next.format(DATETIME_FORMATTER), situation);
        reschedule(next);
    }

    private LocalDateTime fallbackTime() {
        return LocalDateTime.now().plusMinutes(RETRY_MINUTES);
    }

    @Override
    public boolean provideDailyMissionProgress() {
        return true;
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    private record Recruitment(String name, AreaData search, AreaData claim, AreaData countdown) {
    }
}

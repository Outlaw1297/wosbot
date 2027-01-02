package dev.frostguard.tasks.heroes;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.ExpertSkillItemEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.PriorityItemData;
import dev.frostguard.engine.config.PriorityConfigResolver;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Trains expert skills from the configured priority list.
 *
 * <p>When no expert is selected, the Expert List overlay must be opened and a
 * portrait tapped before the Skills controls are usable. List identity uses
 * screenshot portrait templates; skill-page badges remain for post-selection
 * verification.
 */
public class ExpertSkillTrainingRoutine extends DelayedTask {

    /** Hat button labeled Expert List on the 11 Nov 2026 expert building. */
    static final AreaData EXPERT_LIST_BUTTON = new AreaData(new PointData(260, 1165), new PointData(330, 1235));

    /**
     * Expert List overlay portrait band measured on the 2026-12-03 unselected
     * frame. Row 1 starts near y=774; row 2 near y=921.
     */
    static final AreaData EXPERT_LIST_PORTRAIT_AREA =
            new AreaData(new PointData(20, 700), new PointData(700, 1150));

    private static final AreaData SKILLS_TAB =
            new AreaData(new PointData(500, 1232), new PointData(570, 1251));

    private static final int LIST_PORTRAIT_THRESHOLD = 75;

    public ExpertSkillTrainingRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected void execute() {
        String rawPriorities = profile.getConfig(
                ConfigurationKeyEnum.EXPERT_SKILL_TRAINING_PRIORITIES_STRING, String.class);
        List<PriorityItemData> enabledPriorities;
        if (rawPriorities == null || rawPriorities.isBlank()) {
            // The UI displays all ExpertSkillItemEnum entries checked by default without
            // persisting until the user reorders or toggles a row.
            ExpertSkillItemEnum[] all = ExpertSkillItemEnum.values();
            enabledPriorities = new java.util.ArrayList<>(all.length);
            for (int i = 0; i < all.length; i++) {
                enabledPriorities.add(new PriorityItemData(
                        all[i].getIdentifier(), all[i].getDisplayName(), i + 1, true));
            }
        } else {
            enabledPriorities = PriorityConfigResolver.activeRankings(
                    profile,
                    ConfigurationKeyEnum.EXPERT_SKILL_TRAINING_PRIORITIES_STRING);
        }

        if (enabledPriorities.isEmpty()) {
            logWarning("No enabled priorities found for expert skill training. Disabling task.");
            setRecurring(false);
            return;
        }

        // Learn Skills sits under the Expert header and starts below the first City viewport.
        // The book icon identifies the row. The arrow on that row opens the building.
        // Overnight frames show some City lists with Building Queue/Training/Research only —
        // a genuine absent row must not retry every 10 minutes.
        logInfo("Scrolling the City menu for Learn Skills under Expert");
        SidebarRowLookup learnSkills = navigationHelper.findSidebarDestinationRowWithStatus(
                SidebarDestination.EXPERT_TRAINING);
        if (learnSkills.status() == SidebarRowLookup.Status.DESTINATION_ABSENT) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "expertskilltraining", "learn-skills-missing", profile);
            LocalDateTime retryAt = LocalDateTime.now().plusHours(6);
            logInfo("Learn Skills row is absent from the City sidebar. Next check at "
                    + retryAt + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
            reschedule(retryAt);
            marchHelper.closeLeftMenu();
            return;
        }
        if (!navigationHelper.navigateToSidebarDestination(SidebarDestination.EXPERT_TRAINING)) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "expertskilltraining", "learn-skills-missing", profile);
            logInfo("Learn Skills row was not opened under Expert. Retrying in 10 minutes"
                    + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
            reschedule(LocalDateTime.now().plusMinutes(10));
            marchHelper.closeLeftMenu();
            return;
        }
        logInfo("Expert building opened.");

        ImageSearchResultData speedUpButton = templateSearchHelper.locatePattern(
                TemplatesEnum.EXPERT_TRAINING_SPEEDUP_ICON,
                SearchConfig.builder().build());
        if (speedUpButton.isFound()) {
            tapInside(speedUpButton.getPoint(), speedUpButton.getPoint(), 1, 500);
            Duration trainingTime = durationHelper.attemptRecognition(
                    new PointData(292, 284),
                    new PointData(432, 314),
                    5,
                    300,
                    null,
                    GameTimeUtils::isAcceptedFormat,
                    GameTimeUtils::parseDuration);
            if (trainingTime == null) {
                return;
            }
            logInfo("A skill is currently being trained. Rescheduling task to run after training completes in "
                    + trainingTime.toMinutes() + " minutes.");
            reschedule(LocalDateTime.now().plus(trainingTime));
            return;
        }

        logInfo("Opening Expert List.");
        tapInside(EXPERT_LIST_BUTTON.topLeft(), EXPERT_LIST_BUTTON.bottomRight(), 1, 1000);
        logInfo("Searching Expert List for portraits.");

        Map<ExpertListLocator.Expert, PointData> expertListPortraits = new EnumMap<>(ExpertListLocator.Expert.class);

        for (ExpertListLocator.Expert expert : ExpertListLocator.Expert.values()) {
            TemplatesEnum portrait = listPortraitTemplate(expert);
            ImageSearchResultData hit = templateSearchHelper.locatePattern(
                    portrait,
                    SearchConfig.builder()
                            .withThreshold(LIST_PORTRAIT_THRESHOLD)
                            .withMaxAttempts(1)
                            .withArea(EXPERT_LIST_PORTRAIT_AREA)
                            .build());
            if (hit.isFound() && hit.getPoint() != null) {
                expertListPortraits.put(expert, hit.getPoint());
                Integer hint = ExpertListLocator.preferredSlotHint(expert);
                logInfo(expert + " portrait is on Expert List at ("
                        + hit.getPoint().getX() + ", " + hit.getPoint().getY() + ")"
                        + (hint != null ? " (hint slot " + hint + ")" : "")
                        + ".");
            } else {
                logInfo(expert + " portrait was not found on Expert List. Related skills will be skipped.");
            }
        }

        if (expertListPortraits.isEmpty()) {
            LocalDateTime retryAt = ExpertSkillSchedule.emptyListPark(LocalDateTime.now());
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "expertskilltraining", "list-empty", profile);
            logInfo("No experts found on Expert List. Next check at "
                    + retryAt.format(DATETIME_FORMATTER)
                    + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
            reschedule(retryAt);
            return;
        }

        ExpertListLocator.Expert currentExpert = null;
        boolean expertListOpen = true;
        boolean skillsTabOpen = false;
        Set<ExpertListLocator.Expert> badgeFailedExperts = EnumSet.noneOf(ExpertListLocator.Expert.class);
        boolean badgeMissSnapshotTaken = false;

        for (PriorityItemData priorityItem : enabledPriorities) {
            ExpertSkillItemEnum skillItem = ExpertSkillItemEnum.fromIdentifier(priorityItem.getIdentifier());
            if (skillItem == null) {
                logWarning("Unknown expert skill priority identifier: " + priorityItem.getIdentifier());
                continue;
            }
            ExpertListLocator.Expert expert = expertFromSkill(skillItem);

            if (badgeFailedExperts.contains(expert)) {
                continue;
            }
            if (!expertListPortraits.containsKey(expert) && currentExpert != expert) {
                logInfo("Skipping " + priorityItem.getName() + " because " + expert + " is not available.");
                continue;
            }
            logInfo("Training skill: " + priorityItem.getName() + " for expert: " + expert);

            if (currentExpert == null || !currentExpert.equals(expert)) {
                PointData listPortrait = expertListPortraits.get(expert);
                if (listPortrait == null) {
                    logInfo("Expert List has no portrait for " + expert + ". Skipping "
                            + priorityItem.getName() + ".");
                    continue;
                }
                if (!expertListOpen) {
                    // Skills tab has no carousel arrows (tapping (671,650) hits the skill card);
                    // back out to the Expert lobby and reopen Expert List to select the next expert.
                    logInfo("Switching from " + currentExpert + " to " + expert + " via Expert List.");
                    pressBack();
                    sleepTask(600);
                    tapInside(EXPERT_LIST_BUTTON.topLeft(), EXPERT_LIST_BUTTON.bottomRight(), 1, 800);
                    expertListOpen = true;
                    skillsTabOpen = false;
                }
                logInfo("Selecting " + expert + " from Expert List at ("
                        + listPortrait.getX() + ", " + listPortrait.getY() + ").");
                tapNear(listPortrait);
                sleepTask(1000);
                expertListOpen = false;
                skillsTabOpen = false;

                TemplatesEnum expertBadgeTemplate = getExpertTemplate(skillItem);
                ImageSearchResultData expertBadgeResult = templateSearchHelper.locatePattern(
                        expertBadgeTemplate,
                        SearchConfig.builder()
                                .withThreshold(90)
                                .withMaxAttempts(2)
                                .build());

                if (!expertBadgeResult.isFound()) {
                    logInfo("Portrait tap did not open " + expert + ". Selecting that expert from the list once more.");
                    pressBack();
                    sleepTask(600);
                    tapInside(EXPERT_LIST_BUTTON.topLeft(), EXPERT_LIST_BUTTON.bottomRight(), 1, 800);
                    tapNear(listPortrait);
                    sleepTask(1000);
                    expertBadgeResult = templateSearchHelper.locatePattern(
                            expertBadgeTemplate,
                            SearchConfig.builder()
                                    .withThreshold(90)
                                    .withMaxAttempts(2)
                                    .build());
                }
                if (!expertBadgeResult.isFound()) {
                    badgeFailedExperts.add(expert);
                    String snapshot = "";
                    if (!badgeMissSnapshotTaken) {
                        snapshot = TaskDiagnosticSnapshots.capture(
                                emuManager, EMULATOR_NUMBER, "expertskilltraining", "badge-missing", profile);
                        badgeMissSnapshotTaken = true;
                    }
                    logInfo("Could not verify navigation to expert: " + expert
                            + ". Badge not found. Skipping remaining " + expert + " skills"
                            + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
                    continue;
                }
                currentExpert = expert;
            } else {
                logInfo("Already on expert " + expert + " page, skipping navigation.");
            }

            if (!skillsTabOpen) {
                logInfo("Opening Skills tab after expert selection.");
                tapInside(SKILLS_TAB.topLeft(), SKILLS_TAB.bottomRight(), 1, 500);
                skillsTabOpen = true;
            }

            AreaData skillArea = getSkillArea(skillItem);
            tapInside(skillArea.topLeft(), skillArea.bottomRight(), 1, 300);

            ImageSearchResultData learnResult = templateSearchHelper.locatePattern(
                    TemplatesEnum.EXPERT_TRAINING_LEARN_BUTTON,
                    SearchConfig.builder()
                            .withThreshold(90)
                            .withMaxAttempts(3)
                            .build());

            if (!learnResult.isFound()) {
                logInfo("Skill " + priorityItem.getName() + " is either maxed or locked. Skipping.");
                continue;
            }

            tapInside(learnResult);
            sleepTask(500);

            learnResult = templateSearchHelper.locatePattern(
                    TemplatesEnum.EXPERT_TRAINING_LEARN_BUTTON,
                    SearchConfig.builder()
                            .withThreshold(90)
                            .withMaxAttempts(3)
                            .build());
            if (learnResult.isFound()) {
                logInfo("Skill " + priorityItem.getName() + " has no available skill points to learn. Skipping.");
                tapInside(new PointData(360, 33), new PointData(374, 44), 3, 300);
                continue;
            }

            List<LearningTime> timesDescending = List.of(
                    LearningTime.TIME_23_00_00,
                    LearningTime.TIME_10_00_00,
                    LearningTime.TIME_02_00_00,
                    LearningTime.TIME_00_10_00);

            for (LearningTime learningTime : timesDescending) {
                AreaData timeCheckboxArea = getLearningTimeCheckbox(learningTime);
                tapInside(timeCheckboxArea.topLeft(), timeCheckboxArea.bottomRight(), 1, 300);
                tapInside(new PointData(474, 888), new PointData(579, 910), 1, 400);

                ImageSearchResultData badgeResult = templateSearchHelper.locatePattern(
                        getExpertTemplate(skillItem),
                        SearchConfig.builder()
                                .withThreshold(90)
                                .withMaxAttempts(3)
                                .build());

                if (badgeResult.isFound()) {
                    logInfo("Successfully started training for skill: " + priorityItem.getName() + " with duration: "
                            + learningTime.label());
                    this.reschedule(LocalDateTime.now().plus(learningTime.duration()));
                    pressBack();
                    pressBack();
                    return;
                }
                tapInside(new PointData(284, 329), new PointData(452, 359), 1, 300);
                if (learningTime.equals(LearningTime.TIME_00_10_00)) {
                    logInfo("All time options failed, but skill training did not start. Forcing 10 minutes option as last resort.");
                    tapInside(timeCheckboxArea.topLeft(), timeCheckboxArea.bottomRight(), 1, 400);
                    tapInside(new PointData(454, 777), new PointData(573, 800), 1, 400);
                    reschedule(LocalDateTime.now().plus(LearningTime.TIME_00_10_00.duration()));
                    return;
                }
            }
        }

        LocalDateTime retryAt = ExpertSkillSchedule.nothingTrainedPark(LocalDateTime.now());
        logInfo("No expert skill training started this visit. Next check at "
                + retryAt.format(DATETIME_FORMATTER) + ".");
        reschedule(retryAt);
    }

    private ExpertListLocator.Expert expertFromSkill(ExpertSkillItemEnum expertSkillItem) {
        return switch (expertSkillItem) {
            case AGNES_SLOT_1, AGNES_SLOT_2, AGNES_SLOT_3, AGNES_SLOT_4 -> ExpertListLocator.Expert.AGNES;
            case CYRILLE_SLOT_1, CYRILLE_SLOT_2, CYRILLE_SLOT_3, CYRILLE_SLOT_4 -> ExpertListLocator.Expert.CYRILLE;
            case HOLGER_SLOT_1, HOLGER_SLOT_2, HOLGER_SLOT_3, HOLGER_SLOT_4 -> ExpertListLocator.Expert.HOLGER;
            case ROMULUS_SLOT_1, ROMULUS_SLOT_2, ROMULUS_SLOT_3, ROMULUS_SLOT_4 -> ExpertListLocator.Expert.ROMULUS;
            case BALDUR_SLOT_1, BALDUR_SLOT_2, BALDUR_SLOT_3, BALDUR_SLOT_4 -> ExpertListLocator.Expert.BALDUR;
            case FABIAN_SLOT_1, FABIAN_SLOT_2, FABIAN_SLOT_3, FABIAN_SLOT_4 -> ExpertListLocator.Expert.FABIAN;
        };
    }

    private TemplatesEnum listPortraitTemplate(ExpertListLocator.Expert expert) {
        return switch (expert) {
            case AGNES -> TemplatesEnum.EXPERT_LIST_AGNES_PORTRAIT;
            case CYRILLE -> TemplatesEnum.EXPERT_LIST_CYRILLE_PORTRAIT;
            case HOLGER -> TemplatesEnum.EXPERT_LIST_HOLGER_PORTRAIT;
            case ROMULUS -> TemplatesEnum.EXPERT_LIST_ROMULUS_PORTRAIT;
            case BALDUR -> TemplatesEnum.EXPERT_LIST_BALDUR_PORTRAIT;
            case FABIAN -> TemplatesEnum.EXPERT_LIST_FABIAN_PORTRAIT;
        };
    }

    public TemplatesEnum getExpertTemplate(ExpertSkillItemEnum expertSkillItem) {
        return switch (expertSkillItem) {
            case AGNES_SLOT_1, AGNES_SLOT_2, AGNES_SLOT_3, AGNES_SLOT_4 ->
                TemplatesEnum.EXPERT_TRAINING_AGNES_BADGE;
            case CYRILLE_SLOT_1, CYRILLE_SLOT_2, CYRILLE_SLOT_3, CYRILLE_SLOT_4 ->
                TemplatesEnum.EXPERT_TRAINING_CYRILLE_BADGE;
            case HOLGER_SLOT_1, HOLGER_SLOT_2, HOLGER_SLOT_3, HOLGER_SLOT_4 ->
                TemplatesEnum.EXPERT_TRAINING_HOLGER_BADGE;
            case ROMULUS_SLOT_1, ROMULUS_SLOT_2, ROMULUS_SLOT_3, ROMULUS_SLOT_4 ->
                TemplatesEnum.EXPERT_TRAINING_ROMULUS_BADGE;
            case BALDUR_SLOT_1, BALDUR_SLOT_2, BALDUR_SLOT_3, BALDUR_SLOT_4 ->
                TemplatesEnum.EXPERT_TRAINING_BALDUR_BADGE;
            case FABIAN_SLOT_1, FABIAN_SLOT_2, FABIAN_SLOT_3, FABIAN_SLOT_4 ->
                TemplatesEnum.EXPERT_TRAINING_FABIAN_BADGE;
        };
    }

    private AreaData getSkillArea(ExpertSkillItemEnum skillItem) {
        return switch (skillItem) {
            case CYRILLE_SLOT_1, AGNES_SLOT_1, HOLGER_SLOT_1, ROMULUS_SLOT_1, BALDUR_SLOT_1, FABIAN_SLOT_1 ->
                new AreaData(new PointData(62, 1032), new PointData(132, 1102));
            case CYRILLE_SLOT_2, AGNES_SLOT_2, HOLGER_SLOT_2, ROMULUS_SLOT_2, BALDUR_SLOT_2, FABIAN_SLOT_2 ->
                new AreaData(new PointData(237, 1032), new PointData(307, 1102));
            case CYRILLE_SLOT_3, AGNES_SLOT_3, HOLGER_SLOT_3, ROMULUS_SLOT_3, BALDUR_SLOT_3, FABIAN_SLOT_3 ->
                new AreaData(new PointData(412, 1032), new PointData(482, 1102));
            case CYRILLE_SLOT_4, AGNES_SLOT_4, HOLGER_SLOT_4, ROMULUS_SLOT_4, BALDUR_SLOT_4, FABIAN_SLOT_4 ->
                new AreaData(new PointData(587, 1032), new PointData(657, 1102));
        };
    }

    public record LearningTime(String label, Duration duration) {
        public static final LearningTime TIME_00_10_00 = new LearningTime("00:10:00", Duration.ofMinutes(10));
        public static final LearningTime TIME_02_00_00 = new LearningTime("02:00:00", Duration.ofHours(2));
        public static final LearningTime TIME_10_00_00 = new LearningTime("10:00:00", Duration.ofHours(10));
        public static final LearningTime TIME_23_00_00 = new LearningTime("23:00:00", Duration.ofHours(23));
    }

    private AreaData getLearningTimeCheckbox(LearningTime time) {
        if (time.equals(LearningTime.TIME_00_10_00)) {
            return new AreaData(new PointData(90, 686), new PointData(114, 711));
        }
        if (time.equals(LearningTime.TIME_02_00_00)) {
            return new AreaData(new PointData(373, 688), new PointData(402, 713));
        }
        if (time.equals(LearningTime.TIME_10_00_00)) {
            return new AreaData(new PointData(90, 766), new PointData(116, 792));
        }
        if (time.equals(LearningTime.TIME_23_00_00)) {
            return new AreaData(new PointData(373, 765), new PointData(403, 792));
        }
        throw new IllegalArgumentException("Unknown learning time: " + time);
    }
}

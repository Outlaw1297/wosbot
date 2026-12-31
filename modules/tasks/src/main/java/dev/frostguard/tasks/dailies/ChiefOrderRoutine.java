package dev.frostguard.tasks.dailies;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;

public class ChiefOrderRoutine extends DelayedTask {

public enum ChiefOrderType {

		RUSH_JOB("Rush Job", TemplatesEnum.CHIEF_ORDER_RUSH_JOB, 24),
		URGENT_MOBILIZATION("Urgent Mobilization", TemplatesEnum.CHIEF_ORDER_URGENT_MOBILISATION, 8),
		PRODUCTIVITY_DAY("Productivity Day", TemplatesEnum.CHIEF_ORDER_PRODUCTIVITY_DAY, 12),
		// Current 720x1280 shelf (2x3). Crunch Time detail shows a 12h cooldown.
		// Comprehensive Care detail shows 4h, applied only after a successful enact.
		// The other new shelf orders use 12h until measured otherwise.
		CRUNCH_TIME("Crunch Time", TemplatesEnum.CHIEF_ORDER_CRUNCH_TIME, 12),
		COMPREHENSIVE_CARE("Comprehensive Care", TemplatesEnum.CHIEF_ORDER_COMPREHENSIVE_CARE, 4),
		DOUBLE_TIME("Double Time", TemplatesEnum.CHIEF_ORDER_DOUBLE_TIME, 12),
		ADVANCED_TRAINING("Advanced Training", TemplatesEnum.CHIEF_ORDER_ADVANCED_TRAINING, 12),
		DAWN_ALLIANCE_COMMENDATION("Dawn Alliance Commendation",
				TemplatesEnum.CHIEF_ORDER_DAWN_ALLIANCE_COMMENDATION, 12);

		private final String description;
		private final TemplatesEnum template;
		private final int cooldownHours;

		ChiefOrderType(String description, TemplatesEnum template, int cooldownHours) {
			this.description = description;
			this.template = template;
			this.cooldownHours = cooldownHours;
		}

		public String getDescription() {
			return description;
		}

		public TemplatesEnum getTemplate() {
			return template;
		}

		public int getCooldownHours() {
			return cooldownHours;
		}
	}

private static final int ERROR_RETRY_MINUTES_VALUE = 10;
private static final int BLOCKED_RECHECK_MINUTES = 60;

private final ChiefOrderType chiefOrderType;

public ChiefOrderRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask, ChiefOrderType chiefOrderType) {
		super(profile, tpTask);
		this.chiefOrderType = chiefOrderType;
	}

@Override
	public LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.HOME;
	}

@Override
	protected boolean acceptsInjections() {
		// The Alliance Help shortcut sits over the bottom-right book, so a queued
		// help tap during the opening transition opens that book instead.
		return false;
	}

@Override
	protected void execute() {
		logInfo(routineLogChiefOrderLine("Initiating Chief Order : " + chiefOrderType.getDescription() +
				" (Cooldown: " + chiefOrderType.getCooldownHours() + " hours)"));

		if (!openUpChiefOrderMenu()) {
			manageTaskFailure("Failed to open Chief Order menu");
			return;
		}

		try {
			EnactResult result = EnactResult.WRONG_ORDER;
			for (int attempt = 0; attempt < 2 && result == EnactResult.WRONG_ORDER; attempt++) {
				if (attempt > 0) {
					pressBack();
				}
				OrderSelection selection = chooseOrderType();
				if (selection == OrderSelection.NOT_ON_SHELF) {
					skipUntilLevelCounterpartChanges(shelfLevelNote());
					return;
				}
				if (selection == OrderSelection.ABSENT_FROM_SHELF) {
					skipUntilLevelCounterpartChanges(chiefOrderType.getDescription()
							+ " is not on this shelf.");
					return;
				}
				if (selection != OrderSelection.SELECTED) {
					manageTaskFailure(chiefOrderType.getDescription()
							+ " button not detected or currently on cooldown");
					return;
				}
				result = enactOrderFlow();
			}

			switch (result) {
				case ENACTED -> queueNextRun();
				case BLOCKED -> {
					// The book was opened and left unused. The next check is already scheduled.
				}
				case WRONG_ORDER -> manageTaskFailure("A different order page opened twice");
				case FAILED -> manageTaskFailure("Failed to enact order");
			}
		} finally {
			returnToCityHome();
		}
	}

	protected void returnToCityHome() {
		try {
			// ensureCorrectScreenLocation alone can leave the Chief Order shelf open when
			// Home anchors still match under the overlay; dismiss the shelf explicitly first.
			for (int attempt = 0; attempt < 4; attempt++) {
				if (!isChiefOrderScreenOpen()) {
					break;
				}
				logInfo(routineLogChiefOrderLine(
						"Chief Order screen still open after pass; pressing Back to return to city Home."));
				pressBack();
				sleepTask(800);
			}
			navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME, this::checkPreemption);
		} catch (RuntimeException failure) {
			logWarning(routineLogChiefOrderLine(
					"Could not confirm city Home screen after Chief Order: " + failure.getMessage()));
		}
	}

	private String readChiefOrderHeader() {
		try {
			String text = emuManager.readText(EMULATOR_NUMBER,
					new PointData(180, 10), new PointData(540, 80),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS, true);
			return text == null ? "" : text.trim();
		} catch (Exception ignored) {
			return "";
		}
	}

	private boolean isChiefOrderScreenOpen() {
		if (isChiefOrderHeaderText(readChiefOrderHeader())) {
			return true;
		}
		try {
			String body = emuManager.readText(EMULATOR_NUMBER,
					new PointData(120, 320), new PointData(600, 780),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS, true);
			return isChiefOrderDetailText(body);
		} catch (Exception ignored) {
			return false;
		}
	}

	static boolean isChiefOrderHeaderText(String headerText) {
		if (headerText == null || headerText.isBlank()) {
			return false;
		}
		String normalized = headerText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
		return normalized.contains("chieforder") || normalized.contains("chieford");
	}

	static boolean isChiefOrderDetailText(String bodyText) {
		if (bodyText == null || bodyText.isBlank()) {
			return false;
		}
		String normalized = bodyText.toLowerCase(java.util.Locale.ROOT);
		if (normalized.contains("chief order effect") || normalized.contains("chieforder effect")) {
			return true;
		}
		return normalized.contains("on cooldown") && (normalized.contains("rush job")
				|| normalized.contains("comprehensive care")
				|| normalized.contains("urgent mobilization")
				|| normalized.contains("productivity day")
				|| normalized.contains("double time")
				|| normalized.contains("crunch time")
				|| normalized.contains("advanced training")
				|| normalized.contains("festivities")
				|| normalized.contains("dawn alliance"));
	}

private String routineLogChiefOrderLine(String note) {
        return "ChiefOrderRoutine | " + note;
    }

private boolean openUpChiefOrderMenu() {
		logInfo(routineLogChiefOrderLine("Looking for Chief Order menu access button"));

		ImageSearchResultData menuButton = locateShelfIcon(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON);

		if (!menuButton.isFound()) {
			logError(routineLogChiefOrderLine("Chief Order menu button not detected"));
			return false;
		}

		logInfo(routineLogChiefOrderLine("Chief Order menu button detected. Pressing to open menu"));
		tapInside(menuButton);
		sleepTask(2000);


		return true;
	}

private void manageTaskFailure(String reason) {
		logWarning(routineLogChiefOrderLine("Routine pass did not complete: " + reason));

		LocalDateTime retryTime = currentTime().plusMinutes(ERROR_RETRY_MINUTES_VALUE);
		reschedule(retryTime);

		logInfo(routineLogChiefOrderLine("Task rescheduled to retry in " + ERROR_RETRY_MINUTES_VALUE + " minutes"));
	}

private OrderSelection chooseOrderType() {
		sleepTask(1500);


		logInfo(routineLogChiefOrderLine("Scanning for Chief Order type: " + chiefOrderType.getDescription()));

		ImageSearchResultData orderButton = locateShelfIcon(chiefOrderType.getTemplate());

		if (!orderButton.isFound()) {
			String title = readDetailTitle();
			if (ChiefOrderShelfNames.namesAnyOrder(title)) {
				logInfo(routineLogChiefOrderLine("The '" + title.trim()
						+ "' page was open instead of the shelf. Returning to the shelf."));
				pressBack();
				sleepTask(1500);
				orderButton = locateShelfIcon(chiefOrderType.getTemplate());
			}
		}

		if (!orderButton.isFound()) {
			return resolveMissingIcon();
		}

		logInfo(routineLogChiefOrderLine(chiefOrderType.getDescription() + " button detected. Pressing to activate"));
		tapInside(orderButton);
		sleepTask(1500);


		return OrderSelection.SELECTED;
	}

// Crunch Time replaces Urgent Mobilization, Advanced Training replaces
// Productivity Day, and Dawn Alliance Commendation replaces Festivities, once
// the account levels up. A shelf contains only one book from each pair.
// Festivities is the bottom-right book until that upgrade. It is not a
// scheduled order and has no icon template, so only its nameplate identifies
// the pair. An Active or cooldown ribbon covers the book icon, so the
// nameplate underneath is the fallback.
private static final PointData[][] SHELF_NAMEPLATES = {
		{new PointData(105, 448), new PointData(340, 500)},
		{new PointData(375, 448), new PointData(620, 500)},
		{new PointData(105, 762), new PointData(340, 824)},
		{new PointData(375, 762), new PointData(620, 824)},
		{new PointData(105, 1086), new PointData(340, 1148)},
		{new PointData(375, 1086), new PointData(620, 1148)}
};

private static final OcrSettingsData SHELF_NAMEPLATE_TEXT = OcrSettingsData.builder()
		.textLayout(TextLayout.SINGLE_LINE)
		.allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
		.build();

private PointData bookTap(int index) {
		PointData[] corners = SHELF_NAMEPLATES[index];
		int x = (corners[0].getX() + corners[1].getX()) / 2;
		int y = corners[0].getY() - 90;
		return new PointData(x, y);
	}

void openShelfBook(PointData point) {
		tapNear(point);
	}

	private boolean reopenShelfBookIfStillVisible() {
		for (int index = 0; index < SHELF_NAMEPLATES.length; index++) {
			String caption = readShelfCaption(index);
			if (ChiefOrderShelfNames.mentions(caption, chiefOrderType)) {
				logInfo(routineLogChiefOrderLine(chiefOrderType.getDescription()
						+ " book was still on the shelf. Opening it again."));
				openShelfBook(bookTap(index));
				return true;
			}
		}
		return false;
	}

private ChiefOrderType levelCounterpart() {
		return switch (chiefOrderType) {
			case CRUNCH_TIME -> ChiefOrderType.URGENT_MOBILIZATION;
			case URGENT_MOBILIZATION -> ChiefOrderType.CRUNCH_TIME;
			case ADVANCED_TRAINING -> ChiefOrderType.PRODUCTIVITY_DAY;
			case PRODUCTIVITY_DAY -> ChiefOrderType.ADVANCED_TRAINING;
			default -> null;
		};
	}

private OrderSelection resolveMissingIcon() {
		ChiefOrderType counterpart = levelCounterpart();
		if (counterpart != null && locateShelfIcon(counterpart.getTemplate()).isFound()) {
			return OrderSelection.NOT_ON_SHELF;
		}
		int ownSlot = -1;
		int namedBooks = 0;
		for (int index = 0; index < SHELF_NAMEPLATES.length; index++) {
			String caption = readShelfCaption(index);
			if (captionIsLevelCounterpart(caption, counterpart)) {
				return OrderSelection.NOT_ON_SHELF;
			}
			if (ChiefOrderShelfNames.namesAnyOrder(caption)) {
				namedBooks++;
			}
			if (ChiefOrderShelfNames.mentions(caption, chiefOrderType)) {
				ownSlot = index;
				break;
			}
		}
		if (ownSlot >= 0) {
			logInfo(routineLogChiefOrderLine(chiefOrderType.getDescription()
					+ " nameplate matched. Opening the book."));
			openShelfBook(bookTap(ownSlot));
			sleepTask(1500);
			return OrderSelection.SELECTED;
		}
		// A level-paired order is expected to be missing on one side of the upgrade.
		// Other readable nameplates prove the shelf itself was open.
		boolean levelPaired = counterpart != null
				|| chiefOrderType == ChiefOrderType.DAWN_ALLIANCE_COMMENDATION;
		if (levelPaired && namedBooks >= 2) {
			return OrderSelection.ABSENT_FROM_SHELF;
		}
		return OrderSelection.UNAVAILABLE;
	}

private boolean captionIsLevelCounterpart(String caption, ChiefOrderType counterpart) {
		if (counterpart != null && ChiefOrderShelfNames.mentions(caption, counterpart)) {
			return true;
		}
		return chiefOrderType == ChiefOrderType.DAWN_ALLIANCE_COMMENDATION
				&& ChiefOrderShelfNames.mentionsFestivities(caption);
	}

private void skipUntilLevelCounterpartChanges(String note) {
		pressBack();
		sleepTask(1000);
		LocalDateTime nextCheck = currentTime().plusHours(chiefOrderType.getCooldownHours());
		reschedule(nextCheck);
		logInfo(routineLogChiefOrderLine(note
				+ " Order was not enacted. Next check at " + nextCheck));
	}

private String shelfLevelNote() {
		String present = levelCounterpartDescription();
		boolean upgradedPast = chiefOrderType == ChiefOrderType.URGENT_MOBILIZATION
				|| chiefOrderType == ChiefOrderType.PRODUCTIVITY_DAY;
		if (upgradedPast) {
			return chiefOrderType.getDescription() + " is not on this shelf. "
					+ present
					+ " is present, so the account has upgraded past "
					+ chiefOrderType.getDescription() + ".";
		}
		return chiefOrderType.getDescription() + " is not on this shelf. "
				+ present
				+ " is still present, so the account has not upgraded to "
				+ chiefOrderType.getDescription() + ".";
	}

private String levelCounterpartDescription() {
		ChiefOrderType counterpart = levelCounterpart();
		if (counterpart != null) {
			return counterpart.getDescription();
		}
		return "Festivities";
	}

private enum OrderSelection {
		SELECTED,
		NOT_ON_SHELF,
		ABSENT_FROM_SHELF,
		UNAVAILABLE
	}

ImageSearchResultData locateShelfIcon(TemplatesEnum template) {
		return templateSearchHelper.locatePattern(template, SearchConfigConstants.DEFAULT_SINGLE);
	}

String readShelfCaption(int index) {
		PointData[] corners = SHELF_NAMEPLATES[index];
		String text = stringHelper.attemptRecognition(
				corners[0], corners[1], 1, 0L, SHELF_NAMEPLATE_TEXT,
				Objects::nonNull, value -> value);
		return text == null ? "" : text;
	}

LocalDateTime currentTime() {
		return LocalDateTime.now();
	}

static final AreaData DETAIL_TITLE = AreaData.of(215, 565, 505, 620);

static final OcrSettingsData DETAIL_TITLE_TEXT = OcrSettingsData.builder()
		.textLayout(TextLayout.TEXT_BLOCK)
		.allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
		.build();

String readDetailTitle() {
		String text = stringHelper.attemptRecognition(
				DETAIL_TITLE.topLeft(), DETAIL_TITLE.bottomRight(), 1, 0L, DETAIL_TITLE_TEXT,
				Objects::nonNull, value -> value);
		return text == null ? "" : text;
	}

private enum EnactResult {
		ENACTED,
		BLOCKED,
		WRONG_ORDER,
		FAILED
	}

private EnactResult enactOrderFlow() {
		sleepTask(1500);

		String title = readDetailTitle();
		if (!ChiefOrderShelfNames.mentions(title, chiefOrderType) && reopenShelfBookIfStillVisible()) {
			sleepTask(1500);
			title = readDetailTitle();
		}
		if (ChiefOrderShelfNames.namesOtherOrder(title, chiefOrderType)) {
			logInfo(routineLogChiefOrderLine("The '" + title.trim() + "' page opened instead of "
					+ chiefOrderType.getDescription() + ". Leaving it unused."));
			return EnactResult.WRONG_ORDER;
		}

		logInfo(routineLogChiefOrderLine("Scanning for Chief Order Enact button"));

		ImageSearchResultData enactButton = locateShelfIcon(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON);
		String status = readEnactStatus();
		boolean enabled = enactButton.isFound() && enactControlEnabled(enactButton);

		if (enabled) {
			logInfo(routineLogChiefOrderLine("Enact button detected. Pressing to enact order"));
			tapInside(enactButton);
			sleepTask(1000);


			pressBack();
			sleepTask(5000);


			logInfo(routineLogChiefOrderLine(chiefOrderType.getDescription() + " activated finished cleanly"));
			return EnactResult.ENACTED;
		}

		if (ChiefOrderEnactability.blockedByStatus(status) || enactButton.isFound()) {
			leaveOrderUnused(status);
			return EnactResult.BLOCKED;
		}

		Duration remainingCooldown = readActiveCooldown();
		if (remainingCooldown != null && !remainingCooldown.isNegative() && !remainingCooldown.isZero()) {
			pressBack();
			sleepTask(1000);
			LocalDateTime nextCheck = currentTime().plus(remainingCooldown).plusMinutes(1);
			reschedule(nextCheck);
			logInfo(routineLogChiefOrderLine(chiefOrderType.getDescription()
					+ " is on cooldown (" + remainingCooldown.toHours() + "h "
					+ remainingCooldown.toMinutesPart() + "m). Next check at " + nextCheck));
			return EnactResult.BLOCKED;
		}

		String snapshot = dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots.capture(
				emuManager, EMULATOR_NUMBER, "chieforder", "enact-missing", profile);
		logError(routineLogChiefOrderLine("Chief Order Enact button not detected"
				+ (snapshot.isBlank() ? "" : "; " + snapshot)));
		return EnactResult.FAILED;
	}

	private static final Pattern COOLDOWN_DURATION_PATTERN =
			Pattern.compile("(?:\\d+d\\s*)?\\d{1,2}:\\d{2}:\\d{2}");

	Duration readActiveCooldown() {
		String text = stringHelper.attemptRecognition(
				new PointData(180, 880), new PointData(560, 965), 1, 0L,
				OcrSettingsData.builder()
						.textLayout(TextLayout.SINGLE_LINE)
						.allowedGlyphs("0123456789:dD Oncldw")
						.build(),
				Objects::nonNull, value -> value);
		if (text == null || text.isBlank()) {
			return null;
		}
		Matcher m = COOLDOWN_DURATION_PATTERN.matcher(text.trim());
		if (!m.find()) {
			return null;
		}
		try {
			return GameTimeUtils.parseDuration(m.group());
		} catch (RuntimeException ignored) {
			return null;
		}
	}

private void leaveOrderUnused(String status) {
		pressBack();
		sleepTask(1000);
		LocalDateTime nextCheck = currentTime().plusMinutes(BLOCKED_RECHECK_MINUTES);
		reschedule(nextCheck);
		String reason = ChiefOrderEnactability.blockedByStatus(status)
				? "no sick survivors"
				: "the Enact control is disabled";
		logInfo(routineLogChiefOrderLine(chiefOrderType.getDescription()
				+ " is on the shelf but cannot be enacted (" + reason
				+ "). Order was not enacted. Next check at " + nextCheck));
	}

String readEnactStatus() {
		String text = stringHelper.attemptRecognition(
				new PointData(120, 720), new PointData(600, 980), 1, 0L,
				OcrSettingsData.builder()
						.textLayout(TextLayout.TEXT_BLOCK)
						.allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
						.build(),
				Objects::nonNull, value -> value);
		return text == null ? "" : text;
	}

boolean enactControlEnabled(ImageSearchResultData button) {
		if (button == null || !button.isFound() || button.getPoint() == null) {
			return false;
		}
		try {
			RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
			BufferedImage image = ImageConverter.toBufferedImage(frame);
			return ChiefOrderEnactability.controlEnabled(image, button.getPoint());
		} catch (Exception ex) {
			TaskControlSignals.rethrowControlSignal(ex);
			return false;
		}
	}

private void queueNextRun() {
		LocalDateTime nextExecutionTime = currentTime()
				.plusHours(chiefOrderType.getCooldownHours());

		reschedule(nextExecutionTime);

		logInfo(routineLogChiefOrderLine("Task completed finished cleanly. Next execution in " +
				chiefOrderType.getCooldownHours() + " hours"));
	}
}

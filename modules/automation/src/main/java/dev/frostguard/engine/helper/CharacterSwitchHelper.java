package dev.frostguard.engine.helper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.service.BotOcrEngine;
import dev.frostguard.vision.logging.ProfileContextLogger;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;

// Handles character verification and switching via the in-game profile menu.
public class CharacterSwitchHelper {

    public static final int CHARACTER_SWITCH_RELOAD_DELAY_MS = 5000;

    // Nested roster lists ignore instant default swipes; match sidebar timing.
    static final int ROSTER_SCAN_PASSES = 6;
    static final int ROSTER_SCROLL_DURATION_MS = 500;
    static final int ROSTER_SCROLL_SETTLE_MS = 1000;
    // Chief Profile animates in after the avatar tap; OCR before the settings
    // control is visible reads loading garbage (power, "ID …", fragments).
    static final int PROFILE_OPEN_SETTLE_MS = 2000;
    static final int PROFILE_OPEN_ATTEMPTS = 3;
    static final int PROFILE_READY_ATTEMPTS = 10;
    static final int PROFILE_READY_RETRY_DELAY_MS = 500;
    static final int PROFILE_OCR_SETTLE_MS = 1000;
    static final int PROFILE_OCR_READ_ATTEMPTS = 3;
    static final int PROFILE_MENU_BACK_SETTLE_MS = 800;
    static final int PROFILE_RECOVERY_BACK_SETTLE_MS = 800;
    static final int ROSTER_OPEN_SETTLE_MS = 2500;
    // In-game character IDs are long numeric strings; short digit runs are furnace/power bleed.
    static final int MIN_CHARACTER_ID_DIGITS = 6;
    // Brackets stay allowed so an alliance tag such as [TAG] is not rewritten
    // into nearby letters. Matching still ignores that tag for the name stem.
    static final String NAME_OCR_ALLOWED_CHARS =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 _-[]!";
    private static final Pattern ALLIANCE_TAG_PATTERN = Pattern.compile("\\[([^\\]]+)\\]");
    private static final Pattern SERVER_NUMBER_PATTERN =
            Pattern.compile("(?i)server\\s*#?\\s*(\\d{3,5})");

    /**
     * Names, with their tag, of characters that share a configured name but not its ID, by
     * configured ID. Kept across visits so that the next switch tries the other row first.
     */
    private static final Map<String, Set<String>> NAMESAKES = new ConcurrentHashMap<>();

    private final EmulatorController emu;
    private final String dev;
    private final TapInteractionService taps;
    private final ProfileContextLogger log;
    private final TemplateSearchHelper tpl;
    private final ResilientOcrExecutor<String> ocr;
    private final AccountDescriptor profile;
    private boolean lastSwitchRequiredReload;
    private boolean lastVerifyUnreadable;
    private boolean lastAvatarTapsIgnored;
    private boolean activeCharacterIsAnother;
    private ImageSearchResultData readySettingsHit;

    public CharacterSwitchHelper(EmulatorController emuManager, String emulatorNumber, AccountDescriptor profile) {
        this.emu = emuManager;
        this.dev = emulatorNumber;
        this.taps = TapInteractionService.forController(emuManager, emulatorNumber);
        this.log = new ProfileContextLogger(CharacterSwitchHelper.class, profile);
        this.tpl = new TemplateSearchHelper(emuManager, emulatorNumber, profile);
        this.ocr = new ResilientOcrExecutor<>(new BotOcrEngine(emuManager, emulatorNumber));
        this.profile = profile;
    }

    /** True when the last successful {@link #switchToCharacter} confirmed a real switch. */
    public boolean lastSwitchRequiredReload() {
        return lastSwitchRequiredReload;
    }

    /**
     * True when the last {@link #verifyCurrentCharacter} failed because Chief Profile OCR
     * produced no usable name or ID. Callers must not treat that as a character mismatch.
     */
    public boolean lastVerifyUnreadable() {
        return lastVerifyUnreadable;
    }

    /**
     * True when the last {@link #verifyCurrentCharacter} never left the home screen: every avatar tap
     * was swallowed while home stayed visible, as under a forced in-game guide.
     */
    public boolean lastAvatarTapsIgnored() {
        return lastAvatarTapsIgnored;
    }

    // --- Character verification ---

    public boolean verifyCurrentCharacter(AccountDescriptor p) {
        lastVerifyUnreadable = false;
        lastAvatarTapsIgnored = false;
        activeCharacterIsAnother = false;
        String wantName = p.getCharacterName(), wantId = p.getCharacterId();
        if (blank(wantName) && blank(wantId)) { log.debug("No character config, skipping"); return true; }
        log.info("Verifying character: name='" + wantName + "' id='" + wantId + "'");

        if (!openChiefProfileForVerification()) {
            lastVerifyUnreadable = true;
            return false;
        }
        sleep(PROFILE_OCR_SETTLE_MS);

        LiveCharacter live = readLiveCharacterWithRetries(wantName, wantId);
        log.info("Live char: name='" + live.name() + "' id='" + live.id() + "'");

        if (!hasUsableIdentity(live, wantName, wantId)) {
            lastVerifyUnreadable = true;
            log.warn("Chief Profile OCR unreadable; not treating as character mismatch");
            emu.pressBack(dev);
            return false;
        }

        if (matchesConfigured(live, wantName, wantId)) {
            log.info("Char verified OK from Chief Profile");
            emu.pressBack(dev);
            return true;
        }
        activeCharacterIsAnother = !blank(wantId) && !blank(live.id());
        if (activeCharacterIsAnother && namesMatch(live.name(), wantName)) {
            log.warn("Another character shares the name '" + wantName + "': live='" + live.name() + "' id='"
                    + live.id() + "' wanted id='" + wantId + "'");
            NAMESAKES.computeIfAbsent(wantId, id -> ConcurrentHashMap.newKeySet()).add(normalizeName(live.name()));
        }
        log.info("Char mismatch; live='" + live.name() + "' wanted='" + wantName
                + "'; leaving Chief Profile open for switch");
        return false;
    }

    /**
     * Opens Chief Profile for verification. An overlay left on home after startup
     * can swallow the avatar tap; recover with Back and retry a bounded number of times.
     */
    private boolean openChiefProfileForVerification() {
        boolean alwaysHome = true;
        for (int attempt = 1; attempt <= PROFILE_OPEN_ATTEMPTS; attempt++) {
            taps.tapInside(CommonGameAreas.PROFILE_AVATAR, 1, PROFILE_OPEN_SETTLE_MS);
            if (waitForChiefProfileReady()) {
                return true;
            }
            RawImageData missFrame = emu.captureScreen(dev);
            boolean homeVisible = isHomeScreen(missFrame);
            alwaysHome &= homeVisible;
            log.warn("Chief Profile did not finish loading before OCR (open attempt "
                    + attempt + "/" + PROFILE_OPEN_ATTEMPTS + "); homeVisible=" + homeVisible
                    + "; " + retainProfileOpenMissSnapshot(missFrame));
            if (!shouldPressBackAfterProfileMiss(homeVisible)) {
                // Back on the home screen opens the game's "Quit game?" prompt, so retry the avatar tap instead.
                continue;
            }
            emu.pressBack(dev);
            sleep(PROFILE_RECOVERY_BACK_SETTLE_MS);
        }
        lastAvatarTapsIgnored = alwaysHome;
        return false;
    }

    static boolean shouldPressBackAfterProfileMiss(boolean homeVisible) {
        return !homeVisible;
    }

    private boolean isHomeScreen(RawImageData frame) {
        double threshold = SearchConfigConstants.DEFAULT_SINGLE.getThreshold();
        return emu.locatePattern(dev, frame, TemplatesEnum.GAME_HOME_FURNACE, threshold).isFound()
                || emu.locatePattern(dev, frame, TemplatesEnum.GAME_HOME_WORLD, threshold).isFound();
    }

    private String retainProfileOpenMissSnapshot(RawImageData frame) {
        try {
            DiagnosticSnapshotStore store = DiagnosticSnapshotStore.forCurrentWorkspace();
            if (!store.isEnabled()) {
                return "snapshot=disabled";
            }
            return store.write(frame, "character-switch", profile, "profile-open-miss", Instant.now())
                    .map(path -> "snapshot=" + path)
                    .orElse("snapshot=unavailable; reason=write-failed");
        } catch (RuntimeException failure) {
            return "snapshot=unavailable; reason=" + failure.getClass().getSimpleName();
        }
    }

    // --- Character switching ---

    public boolean switchToCharacter(AccountDescriptor p) {
        lastSwitchRequiredReload = false;
        String target = p.getCharacterName();
        if (blank(target)) { log.error("No character name configured"); return false; }
        log.info("Switching to '" + target + "' server=" + p.getCharacterServer());

        if (!ensureChiefProfileReadyForSwitch()) {
            log.error("Chief Profile settings control not ready for switch");
            return false;
        }
        if (!tapChiefProfileSettings()) {
            log.error("Settings button not found"); return false;
        }
        sleep(PROFILE_MENU_BACK_SETTLE_MS);
        if (!tapTemplate(TemplatesEnum.GAME_PROFILE_SETTINGS_SWITCH_CHARACTER_BUTTON, null)) {
            log.error("Switch Character button not found"); emu.pressBack(dev); return false;
        }
        sleep(ROSTER_OPEN_SETTLE_MS);

        for (int pass = 0; pass < ROSTER_SCAN_PASSES; pass++) {
            log.info("Roster scan " + (pass + 1) + "/" + ROSTER_SCAN_PASSES);
            ImageSearchResultData hit = findInRoster(p);
            if (hit == null) {
                if (pass + 1 >= ROSTER_SCAN_PASSES) {
                    break;
                }
                log.info("Target not visible, scrolling roster durationMs=" + ROSTER_SCROLL_DURATION_MS);
                scrollDown();
                continue;
            }

            // Roster OCR already matched the target; Chief Profile OCR confirms when readable.
            if (!activeCharacterIsAnother && checkmarkAt(hit.getPoint())) {
                log.info("Roster shows already active — confirming from Chief Profile");
                return confirmAlreadyActiveFromChiefProfile(p, true);
            }

            // Tap and confirm
            taps.tapInside(hit, 1, 500); sleep(500);
            if (confirmSwitch(target)) {
                lastSwitchRequiredReload = true;
                sleep(CHARACTER_SWITCH_RELOAD_DELAY_MS);
                log.info("Switch OK");
                return true;
            }
            log.warn("Confirm failed, canceling");
            cancelSwitch();
        }
        log.error("Character not found after " + ROSTER_SCAN_PASSES + " passes");
        return false;
    }

    // --- Roster scanning (merged active + inactive search) ---

    private ImageSearchResultData findInRoster(AccountDescriptor profile) {
        String targetName = profile.getCharacterName();
        String wantServer = normalizeServer(profile.getCharacterServer());
        String wantAlliance = normalizeAlliance(profile.getCharacterAllianceCode());

        TemplateSearchHelper.SearchConfig cfg = TemplateSearchHelper.SearchConfig.builder()
                .withArea(CommonGameAreas.PROFILE_SETTINGS_SWITCH_CHARACTER_CHARACTER_LIST_AREA)
                .withMaxAttempts(3).withThreshold(90).withMaxResults(5).build();

        List<ImageSearchResultData> hits = new ArrayList<>();
        addAll(hits, tpl.locateAllPatterns(TemplatesEnum.GAME_PROFILE_SETTINGS_CHARACTER_FURNACE_LEVEL_ACTIVE, cfg));
        addAll(hits, tpl.locateAllPatterns(TemplatesEnum.GAME_PROFILE_SETTINGS_CHARACTER_FURNACE_LEVEL_INACTIVE, cfg));
        if (hits.isEmpty()) {
            log.info("No furnace indicators in current roster viewport");
            return null;
        }
        log.debug(hits.size() + " furnace indicators found");

        Set<String> namesakes = blank(profile.getCharacterId())
                ? Set.of() : NAMESAKES.getOrDefault(profile.getCharacterId(), Set.of());
        ImageSearchResultData best = null;
        int bestDistance = -1;
        for (ImageSearchResultData h : hits) {
            PointData fp = h.getPoint();
            String name = ocr.attemptRecognition(
                    new PointData(CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_X_START,
                            fp.getY() - CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_TOP_OFFSET_Y),
                    new PointData(CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_X_END,
                            fp.getY() - CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_BOTTOM_OFFSET_Y),
                    2, 200, nameOcrCfg(), t -> t != null && !t.trim().isEmpty(), String::trim);
            if (name == null || name.isBlank()) {
                continue;
            }
            if (!namesMatch(name, targetName)) {
                log.info("Roster name not a match: got='" + name + "' want='" + targetName + "'");
                continue;
            }

            String gotAlliance = parseAllianceTag(name);
            String gotServer = readServerAbove(fp.getY());
            RosterIdentityDecision decision = rosterIdentityDecision(
                    wantServer, gotServer, wantAlliance, gotAlliance);
            if (decision == RosterIdentityDecision.REJECT) {
                log.info("Roster name matched '" + name + "' but rejected: server got='"
                        + gotServer + "' want='" + wantServer + "' alliance got='"
                        + gotAlliance + "' want='" + wantAlliance + "'");
                continue;
            }
            if (activeCharacterIsAnother && checkmarkAt(fp)) {
                log.info("Roster name matched '" + name + "' but rejected: it is active and has another ID");
                continue;
            }
            log.info("Found: '" + name + "' server='" + gotServer + "' alliance='" + gotAlliance + "'");
            if (namesakes.isEmpty()) {
                return h;
            }
            int distance = distanceFromNamesakes(name, namesakes);
            if (distance > bestDistance) {
                best = h;
                bestDistance = distance;
            }
        }
        if (best != null) {
            log.info("Picking the row least like the known namesakes " + namesakes + "; distance=" + bestDistance);
        }
        return best;
    }

    /**
     * How far a roster row reads from the closest known namesake. Case counts because two
     * alliances can differ only in case, such as {@code [ABC]} and {@code [abc]}. This only
     * orders the rows; the ID on Chief Profile decides.
     */
    static int distanceFromNamesakes(String rosterName, Collection<String> namesakes) {
        String row = normalizeName(rosterName);
        return namesakes.stream().mapToInt(namesake -> levenshtein(row, namesake)).min().orElse(0);
    }

    /**
     * Walk upward from the furnace badge until a {@code Server #NNNN} header is
     * readable. Shared-state siblings reuse one header above the first card.
     */
    private String readServerAbove(int furnaceY) {
        for (int offset = CommonGameAreas.CHARACTER_ROSTER_SERVER_SEARCH_MIN_OFFSET_Y;
                offset <= CommonGameAreas.CHARACTER_ROSTER_SERVER_SEARCH_MAX_OFFSET_Y;
                offset += CommonGameAreas.CHARACTER_ROSTER_SERVER_SEARCH_STEP_Y) {
            int bottom = furnaceY - offset;
            int top = bottom - CommonGameAreas.CHARACTER_ROSTER_SERVER_BAND_HEIGHT;
            if (top < 0) {
                break;
            }
            String text = ocr.attemptRecognition(
                    new PointData(CommonGameAreas.CHARACTER_ROSTER_SERVER_X_START, top),
                    new PointData(CommonGameAreas.CHARACTER_ROSTER_SERVER_X_END, bottom),
                    1, 100, serverOcrCfg(), t -> t != null && !t.trim().isEmpty(), String::trim);
            String server = parseServerNumber(text);
            if (!blank(server)) {
                return server;
            }
        }
        return null;
    }

    private boolean checkmarkAt(PointData fp) {
        int cx = fp.getX() + 264, cy = fp.getY() - 40;
        return tpl.locatePattern(TemplatesEnum.GAME_PROFILE_SETTINGS_CHARACTER_ACTIVE_CHECKMARK,
                TemplateSearchHelper.SearchConfig.builder()
                        .withArea(new AreaData(new PointData(cx, cy), new PointData(cx + 60, cy + 60)))
                        .withMaxAttempts(1).withThreshold(90).build()).isFound();
    }

    private boolean confirmAlreadyActiveFromChiefProfile(AccountDescriptor p, boolean rosterNameMatched) {
        // Switch Character list -> Settings -> Chief Profile
        emu.pressBack(dev);
        sleep(PROFILE_MENU_BACK_SETTLE_MS);
        emu.pressBack(dev);
        sleep(PROFILE_OPEN_SETTLE_MS);
        if (!waitForChiefProfileReady()) {
            if (rosterNameMatched) {
                log.warn("Could not return to Chief Profile after roster already-active; "
                        + "accepting roster name match and checkmark");
                leaveMenusAfterRosterAccept();
                return true;
            }
            log.warn("Could not return to Chief Profile after roster already-active");
            return false;
        }
        sleep(PROFILE_OCR_SETTLE_MS);
        LiveCharacter live = readLiveCharacterWithRetries(p.getCharacterName(), p.getCharacterId());
        log.info("Live char after roster already-active: name='" + live.name() + "' id='" + live.id() + "'");
        if (hasUsableIdentity(live, p.getCharacterName(), p.getCharacterId())) {
            if (!matchesConfigured(live, p.getCharacterName(), p.getCharacterId())) {
                log.warn("Roster checkmark present but Chief Profile OCR mismatch");
                return false;
            }
            log.info("Char verified OK from Chief Profile after roster already-active");
        } else if (rosterNameMatched) {
            log.warn("Chief Profile OCR unreadable after roster already-active; "
                    + "accepting roster name match and checkmark");
        } else {
            log.warn("Chief Profile OCR unreadable after roster already-active");
            return false;
        }
        leaveMenusAfterRosterAccept();
        return true;
    }

    private void leaveMenusAfterRosterAccept() {
        emu.pressBack(dev);
        sleep(PROFILE_MENU_BACK_SETTLE_MS);
        lastSwitchRequiredReload = false;
    }

    // --- Confirm / cancel dialog ---

    private boolean confirmSwitch(String expectedName) {
        String dialogName = ocr.attemptRecognition(
                CommonGameAreas.PROFILE_SETTINGS_SWITCH_CHARACTER_CONFIRM_DIALOG_NAME_OCR_AREA.topLeft(),
                CommonGameAreas.PROFILE_SETTINGS_SWITCH_CHARACTER_CONFIRM_DIALOG_NAME_OCR_AREA.bottomRight(),
                2, 200, nameOcrCfg(), t -> t != null && !t.trim().isEmpty(), String::trim);
        if (blank(dialogName) || !namesMatch(dialogName, expectedName)) {
            log.warn("Dialog name mismatch: got='" + dialogName + "' want='" + expectedName + "'");
            return false;
        }
        log.info("Dialog name OK: '" + dialogName + "'");
        return tapTemplate(TemplatesEnum.GAME_PROFILE_SETTINGS_SWITCH_CHARACTER_CONFIRM_BUTTON,
                CommonGameAreas.PROFILE_SETTINGS_SWITCH_CHARACTER_PROMPT_BUTTON_AREA);
    }

    private void cancelSwitch() {
        ImageSearchResultData btn = tpl.locatePattern(
                TemplatesEnum.GAME_PROFILE_SETTINGS_SWITCH_CHARACTER_CANCEL_BUTTON,
                TemplateSearchHelper.SearchConfig.builder()
                        .withArea(CommonGameAreas.PROFILE_SETTINGS_SWITCH_CHARACTER_PROMPT_BUTTON_AREA)
                        .withMaxAttempts(3).withDelay(500).withThreshold(80).build());
        if (btn == null || !btn.isFound()) emu.pressBack(dev);
        else taps.tapInside(btn, 1, 500);
        sleep(500);
    }

    // --- Shared utilities ---

    private boolean ensureChiefProfileReadyForSwitch() {
        if (waitForChiefProfileReady()) {
            return true;
        }
        // Verify may have closed the panel, or the avatar tap never opened it.
        log.info("Re-opening Chief Profile for character switch");
        taps.tapInside(CommonGameAreas.PROFILE_AVATAR, 1, PROFILE_OPEN_SETTLE_MS);
        return waitForChiefProfileReady();
    }

    private boolean waitForChiefProfileReady() {
        readySettingsHit = tpl.locatePattern(
                TemplatesEnum.GAME_PROFILE_SETTINGS_BUTTON,
                TemplateSearchHelper.SearchConfig.builder()
                        .withArea(CommonGameAreas.PROFILE_SETTINGS_BUTTON_AREA)
                        .withMaxAttempts(PROFILE_READY_ATTEMPTS)
                        .withDelay(PROFILE_READY_RETRY_DELAY_MS)
                        .withThreshold(80)
                        .build());
        if (readySettingsHit == null || !readySettingsHit.isFound()) {
            // Overlay chrome can push the gear outside the bottom-right box.
            readySettingsHit = tpl.locatePattern(
                    TemplatesEnum.GAME_PROFILE_SETTINGS_BUTTON,
                    TemplateSearchHelper.SearchConfig.builder()
                            .withMaxAttempts(3)
                            .withDelay(PROFILE_READY_RETRY_DELAY_MS)
                            .withThreshold(80)
                            .build());
        }
        boolean ready = readySettingsHit != null && readySettingsHit.isFound();
        if (ready) {
            log.debug("Chief Profile ready (settings control visible)");
        } else {
            readySettingsHit = null;
        }
        return ready;
    }

    /**
     * Tap the settings control already located by {@link #waitForChiefProfileReady}.
     * A second search right after a successful wait was racing a transient UI frame
     * and logging "Settings button not found" even though readiness had succeeded.
     */
    private boolean tapChiefProfileSettings() {
        if (readySettingsHit != null && readySettingsHit.isFound()) {
            taps.tapInside(readySettingsHit, 1, 500);
            readySettingsHit = null;
            return true;
        }
        return tapTemplate(TemplatesEnum.GAME_PROFILE_SETTINGS_BUTTON,
                CommonGameAreas.PROFILE_SETTINGS_BUTTON_AREA);
    }

    private LiveCharacter readLiveCharacterWithRetries(String wantName, String wantId) {
        LiveCharacter live = readLiveCharacter();
        for (int attempt = 1; attempt < PROFILE_OCR_READ_ATTEMPTS
                && !hasUsableIdentity(live, wantName, wantId); attempt++) {
            log.debug("Chief Profile OCR retry " + (attempt + 1) + "/" + PROFILE_OCR_READ_ATTEMPTS);
            sleep(PROFILE_OCR_SETTLE_MS);
            live = readLiveCharacter();
        }
        return live;
    }

    private LiveCharacter readLiveCharacter() {
        String liveId = sanitizeCharacterId(digitsOnly(ocrRead(CommonGameAreas.CHARACTER_ID_OCR_AREA, idOcrCfg())));
        String liveName = ocrRead(CommonGameAreas.CHARACTER_NAME_OCR_AREA, nameOcrCfg());
        // Loading frames or a too-low name box can OCR the ID label into the name strip.
        if (looksLikeIdLeak(liveName)) {
            log.debug("Discarding leaked ID text from name OCR: '" + liveName + "'");
            liveName = null;
            String fallbackName = ocrRead(CommonGameAreas.CHARACTER_NAME_OCR_FALLBACK_AREA, nameOcrCfg());
            if (!looksLikeIdLeak(fallbackName)) {
                liveName = fallbackName;
            } else if (fallbackName != null) {
                log.debug("Discarding leaked ID text from fallback name OCR: '" + fallbackName + "'");
            }
        }
        return new LiveCharacter(liveName, liveId);
    }

    static String digitsOnly(String ocrText) {
        if (blank(ocrText)) {
            return null;
        }
        String digits = ocrText.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? null : digits;
    }

    static String sanitizeCharacterId(String digits) {
        if (blank(digits)) {
            return null;
        }
        if (digits.length() < MIN_CHARACTER_ID_DIGITS) {
            return null;
        }
        return digits;
    }

    static boolean hasUsableIdentity(LiveCharacter live, String wantName, String wantId) {
        boolean needId = !blank(wantId);
        boolean needName = !blank(wantName);
        if (needId && !blank(live.id())) {
            return true;
        }
        if (needName && !blank(live.name())) {
            return true;
        }
        return false;
    }

    private boolean matchesConfigured(LiveCharacter live, String wantName, String wantId) {
        boolean needId = !blank(wantId);
        boolean needName = !blank(wantName);
        boolean idMatched = needId && idsMatch(live.id(), wantId);
        boolean nameMatched = needName && !blank(live.name()) && namesMatch(live.name(), wantName);
        if (needId && blank(live.id())) {
            log.warn("ID configured but OCR failed");
        }
        if (needName && blank(live.name())) {
            log.warn("Name configured but OCR failed");
        }
        boolean matched = identityMatches(live, wantName, wantId);
        if (matched && idMatched && needName && !nameMatched) {
            log.info("Character ID matched the profile. Accepting this account despite the name OCR.");
        }
        return matched;
    }

    static boolean identityMatches(LiveCharacter live, String wantName, String wantId) {
        boolean needId = !blank(wantId);
        boolean needName = !blank(wantName);
        if (!needId && !needName) {
            return true;
        }
        // Characters on one login can share a name and a state, so a readable ID decides alone.
        if (needId && !blank(live.id())) {
            return idsMatch(live.id(), wantId);
        }
        return needName && !blank(live.name()) && namesMatch(live.name(), wantName);
    }

    // The ID row's copy icon is often read as one extra trailing digit. A profile
    // frame can also glue one stray digit onto each end of the same ID.
    static boolean idsMatch(String ocrId, String expectedId) {
        String live = digitsOnly(ocrId);
        String want = digitsOnly(expectedId);
        if (blank(live) || blank(want) || want.length() < MIN_CHARACTER_ID_DIGITS) {
            return false;
        }
        if (live.equals(want)) {
            return true;
        }
        int extra = live.length() - want.length();
        if (extra == 1) {
            return live.startsWith(want) || live.endsWith(want);
        }
        return extra == 2 && live.substring(1, live.length() - 1).equals(want);
    }

    static boolean looksLikeIdLeak(String ocrText) {
        if (blank(ocrText)) return false;
        String trimmed = ocrText.trim();
        if (trimmed.regionMatches(true, 0, "ID", 0, 2)) return true;
        return trimmed.chars().allMatch(Character::isDigit);
    }

    private boolean tapTemplate(TemplatesEnum t, AreaData area) {
        TemplateSearchHelper.SearchConfig.Builder b = TemplateSearchHelper.SearchConfig.builder()
                .withMaxAttempts(3).withDelay(500).withThreshold(80);
        if (area != null) b.withArea(area);
        ImageSearchResultData hit = tpl.locatePattern(t, b.build());
        if (hit == null || !hit.isFound()) return false;
        taps.tapInside(hit, 1, 500); return true;
    }

    // Roster OCR truncates long names and often glues a short alliance tag.
    // Near-match requires at least this many comparable characters.
    static final int MIN_NEAR_NAME_CHARS = 6;

    // OCR often drops underscores and spacing. A Chief Profile lowercase r is
    // commonly read as !. The roster tag is often glued to the name and one
    // letter of the name is dropped ("jiREXILi Mike", "iREXIL Mike").
    static boolean namesMatch(String ocrText, String expected) {
        if (blank(ocrText) || blank(expected)) return false;
        String live = normalizeName(ocrText).toLowerCase(Locale.ROOT);
        String want = normalizeName(expected).toLowerCase(Locale.ROOT);
        if (want.isEmpty() || live.isEmpty()) return false;
        if (live.contains(want)) return true;
        if (tailMatchesWithOneDroppedLetter(live, want)) return true;
        return rosterNameNearMatch(live, want);
    }

    /**
     * The alliance tag stays in front of the name. Accept the name when the
     * end of the OCR text is the expected name with exactly one letter missing.
     */
    static boolean tailMatchesWithOneDroppedLetter(String live, String want) {
        if (want.length() < 6 || live.length() < want.length() - 1) {
            return false;
        }
        String tail = live.substring(live.length() - (want.length() - 1));
        int read = 0;
        int skipped = 0;
        for (int i = 0; i < want.length(); i++) {
            if (read < tail.length() && want.charAt(i) == tail.charAt(read)) {
                read++;
            } else {
                skipped++;
            }
        }
        return read == tail.length() && skipped == 1;
    }

    /**
     * Accept truncated or lightly mangled roster OCR after stripping a short
     * glued alliance tag. Rejects unrelated sibling rows.
     */
    static boolean rosterNameNearMatch(String live, String want) {
        String candidate = bestNameCandidate(live, want);
        if (candidate.length() < MIN_NEAR_NAME_CHARS) {
            return false;
        }
        if (want.startsWith(candidate) || candidate.startsWith(want)) {
            return true;
        }
        int common = commonPrefixLength(candidate, want);
        // floor(0.7 * len) so Poopybuttt (common 9 of 13) still matches while
        // unrelated siblings with a short shared stem do not.
        int minCommon = Math.max(MIN_NEAR_NAME_CHARS, (int) Math.floor(0.7 * want.length()));
        if (common >= minCommon) {
            return true;
        }
        return levenshteinAtMost(candidate, want, 1);
    }

    /**
     * Prefer a name candidate that shares the longest common prefix with
     * {@code want}, trying the full OCR string and after dropping a 2–4
     * character glued tag prefix.
     */
    static String bestNameCandidate(String live, String want) {
        String best = live;
        int bestScore = commonPrefixLength(live, want);
        for (int tagLen = 2; tagLen <= 4; tagLen++) {
            if (live.length() - tagLen < MIN_NEAR_NAME_CHARS) {
                continue;
            }
            String rest = live.substring(tagLen);
            int score = commonPrefixLength(rest, want);
            if (score > bestScore
                    || (score == bestScore && rest.length() < best.length() && score > 0)) {
                best = rest;
                bestScore = score;
            }
        }
        return best;
    }

    static int commonPrefixLength(String a, String b) {
        int n = Math.min(a.length(), b.length());
        int i = 0;
        while (i < n && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    static boolean levenshteinAtMost(String a, String b, int maxDistance) {
        if (Math.abs(a.length() - b.length()) > maxDistance) {
            return false;
        }
        int distance = levenshtein(a, b);
        return distance >= 0 && distance <= maxDistance;
    }

    static int levenshtein(String a, String b) {
        int m = a.length();
        int n = b.length();
        int[] prev = new int[n + 1];
        int[] cur = new int[n + 1];
        for (int j = 0; j <= n; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= m; i++) {
            cur[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= n; j++) {
                int cost = ca == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = cur;
            cur = swap;
        }
        return prev[n];
    }

    static String normalizeName(String value) {
        return value.replace('!', 'r').replaceAll("[^A-Za-z0-9]", "");
    }

    static String parseAllianceTag(String ocrName) {
        if (blank(ocrName)) {
            return null;
        }
        Matcher matcher = ALLIANCE_TAG_PATTERN.matcher(ocrName);
        if (!matcher.find()) {
            return null;
        }
        String tag = matcher.group(1).trim();
        return tag.isEmpty() ? null : tag;
    }

    static String parseServerNumber(String ocrText) {
        if (blank(ocrText)) {
            return null;
        }
        Matcher matcher = SERVER_NUMBER_PATTERN.matcher(ocrText);
        return matcher.find() ? matcher.group(1) : null;
    }

    static String normalizeServer(String configured) {
        return digitsOnly(configured);
    }

    static String normalizeAlliance(String configured) {
        if (blank(configured)) {
            return null;
        }
        String trimmed = configured.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length() > 2) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Server and alliance disambiguate similar roster names. Missing OCR is not
     * a rejection. Same-state same-alliance siblings still rely on the name.
     */
    static RosterIdentityDecision rosterIdentityDecision(
            String wantServer, String gotServer, String wantAlliance, String gotAlliance) {
        if (!blank(wantServer) && !blank(gotServer) && !wantServer.equals(gotServer)) {
            return RosterIdentityDecision.REJECT;
        }
        if (!blank(wantAlliance) && !blank(gotAlliance)
                && !wantAlliance.equalsIgnoreCase(gotAlliance)) {
            return RosterIdentityDecision.REJECT;
        }
        return RosterIdentityDecision.ACCEPT;
    }

    enum RosterIdentityDecision {
        ACCEPT,
        REJECT
    }

    private String ocrRead(AreaData area, OcrSettingsData cfg) {
        return ocr.attemptRecognition(area, 4, 400L, cfg, t -> t != null && !t.trim().isEmpty(), String::trim);
    }

    private static boolean blank(String s) { return s == null || s.isEmpty(); }

    private void scrollDown() {
        emu.swipeScreen(dev,
                CommonGameAreas.CHARACTER_ROSTER_SCROLL_FROM,
                CommonGameAreas.CHARACTER_ROSTER_SCROLL_TO,
                ROSTER_SCROLL_DURATION_MS);
        sleep(ROSTER_SCROLL_SETTLE_MS);
    }

    private static void addAll(List<ImageSearchResultData> dst, List<ImageSearchResultData> src) {
        if (src != null) dst.addAll(src);
    }

    private OcrSettingsData idOcrCfg() {
        return OcrSettingsData.builder()
                .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                .setAllowedChars("0123456789")
                .setRemoveBackground(true).build();
    }

    static OcrSettingsData nameOcrCfg() {
        return OcrSettingsData.builder()
                .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                .setAllowedChars(NAME_OCR_ALLOWED_CHARS)
                .setRemoveBackground(true).build();
    }

    private OcrSettingsData serverOcrCfg() {
        return OcrSettingsData.builder()
                .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                .setAllowedChars("Server#0123456789 ")
                .setRemoveBackground(true).build();
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    record LiveCharacter(String name, String id) {}
}

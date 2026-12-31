package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;

class CharacterSwitchHelperTest {

    @Test
    void rosterScrollUsesTimedSwipeInsideListArea() {
        PointData from = CommonGameAreas.CHARACTER_ROSTER_SCROLL_FROM;
        PointData to = CommonGameAreas.CHARACTER_ROSTER_SCROLL_TO;
        var list = CommonGameAreas.PROFILE_SETTINGS_SWITCH_CHARACTER_CHARACTER_LIST_AREA;

        assertTrue(isInside(list, from));
        assertTrue(isInside(list, to));
        assertEquals(from.getX(), to.getX());
        assertTrue(from.getY() > to.getY());
        assertEquals(500, CharacterSwitchHelper.ROSTER_SCROLL_DURATION_MS);
        assertEquals(6, CharacterSwitchHelper.ROSTER_SCAN_PASSES);
    }

    @Test
    void homeChiefAvatarMatchesMeasuredTopLeftControl() {
        var avatar = CommonGameAreas.PROFILE_AVATAR;
        var stamina = CommonGameAreas.HUD_STAMINA_ENTRY;

        assertEquals(0, avatar.topLeft().getX());
        assertEquals(1, avatar.topLeft().getY());
        assertEquals(92, avatar.bottomRight().getX());
        assertEquals(78, avatar.bottomRight().getY());
        assertTrue(avatar.bottomRight().getY() < stamina.topLeft().getY());
    }

    @Test
    void chiefProfileWaitsForSettingsControlBeforeOcr() {
        assertEquals(2000, CharacterSwitchHelper.PROFILE_OPEN_SETTLE_MS);
        assertEquals(10, CharacterSwitchHelper.PROFILE_READY_ATTEMPTS);
        assertEquals(500, CharacterSwitchHelper.PROFILE_READY_RETRY_DELAY_MS);
        assertEquals(1000, CharacterSwitchHelper.PROFILE_OCR_SETTLE_MS);
        assertEquals(2500, CharacterSwitchHelper.ROSTER_OPEN_SETTLE_MS);
        assertTrue(CharacterSwitchHelper.PROFILE_OPEN_SETTLE_MS
                + CharacterSwitchHelper.PROFILE_READY_ATTEMPTS
                        * CharacterSwitchHelper.PROFILE_READY_RETRY_DELAY_MS
                >= 5000);
    }

    @Test
    void chiefProfileIdentityRegionsKeepNameAboveIdRow() {
        var name = CommonGameAreas.CHARACTER_NAME_OCR_AREA;
        var fallback = CommonGameAreas.CHARACTER_NAME_OCR_FALLBACK_AREA;
        var id = CommonGameAreas.CHARACTER_ID_OCR_AREA;

        assertEquals(280, name.topLeft().getX());
        assertEquals(840, name.topLeft().getY());
        assertEquals(560, name.bottomRight().getX());
        assertEquals(878, name.bottomRight().getY());

        assertEquals(280, fallback.topLeft().getX());
        assertEquals(820, fallback.topLeft().getY());
        assertEquals(560, fallback.bottomRight().getX());
        assertEquals(860, fallback.bottomRight().getY());
        assertTrue(fallback.bottomRight().getY() <= name.bottomRight().getY());

        assertEquals(250, id.topLeft().getX());
        assertEquals(888, id.topLeft().getY());
        assertEquals(510, id.bottomRight().getX());
        assertEquals(936, id.bottomRight().getY());

        assertTrue(name.bottomRight().getY() <= id.topLeft().getY());
    }

    @Test
    void chiefProfileOpenRetriesAfterOverlaySwallow() {
        assertEquals(3, CharacterSwitchHelper.PROFILE_OPEN_ATTEMPTS);
        assertEquals(800, CharacterSwitchHelper.PROFILE_RECOVERY_BACK_SETTLE_MS);
    }

    @Test
    void profileMissOnHomeRetriesTapInsteadOfBack() {
        assertFalse(CharacterSwitchHelper.shouldPressBackAfterProfileMiss(true));
        assertTrue(CharacterSwitchHelper.shouldPressBackAfterProfileMiss(false));
    }

    @Test
    void digitsOnlyStripsIdLabelNoise() {
        assertEquals("181743604", CharacterSwitchHelper.digitsOnly("ID: 181743604 &)"));
        assertEquals("181743604", CharacterSwitchHelper.digitsOnly("181743604"));
        assertEquals(null, CharacterSwitchHelper.digitsOnly(""));
        assertEquals(null, CharacterSwitchHelper.digitsOnly("no-digits"));
    }

    @Test
    void sanitizeCharacterIdRejectsShortPowerBleedDigits() {
        assertEquals("181743604", CharacterSwitchHelper.sanitizeCharacterId("181743604"));
        assertEquals(null, CharacterSwitchHelper.sanitizeCharacterId("8641"));
        assertEquals(null, CharacterSwitchHelper.sanitizeCharacterId("12345"));
        assertEquals(null, CharacterSwitchHelper.sanitizeCharacterId(""));
        assertEquals(null, CharacterSwitchHelper.sanitizeCharacterId(null));
        assertEquals(6, CharacterSwitchHelper.MIN_CHARACTER_ID_DIGITS);
    }

    @Test
    void characterIdConfirmsTheAccountWhenTheNameIsMisread() {
        assertTrue(CharacterSwitchHelper.idsMatch("2388289376", "238828937"));
        assertTrue(CharacterSwitchHelper.idsMatch("ID: 238828937", "238828937"));
        assertTrue(CharacterSwitchHelper.idsMatch("12388289376", "238828937"));
        assertTrue(CharacterSwitchHelper.idsMatch("6238828937", "238828937"));
        assertFalse(CharacterSwitchHelper.idsMatch("230865030", "238828937"));
        assertFalse(CharacterSwitchHelper.idsMatch("238828937", "2388289376"));
        assertFalse(CharacterSwitchHelper.idsMatch("99123882893788", "238828937"));

        var misreadName = new CharacterSwitchHelper.LiveCharacter("[REX]L!l M!ke", "2388289376");
        assertTrue(CharacterSwitchHelper.identityMatches(misreadName, "Lil Mike", "238828937"));
        assertFalse(CharacterSwitchHelper.identityMatches(
                new CharacterSwitchHelper.LiveCharacter("[REX]Earl Grey", "230865030"),
                "Lil Mike",
                "238828937"));
    }

    @Test
    void aReadableIdDecidesWhenTwoCharactersShareAName() {
        var namesake = new CharacterSwitchHelper.LiveCharacter("[ABC ]Wolfy", "1111111116");
        var configured = new CharacterSwitchHelper.LiveCharacter("[abc]Wolfy", "2222222226");
        var unreadId = new CharacterSwitchHelper.LiveCharacter("[abc]Wolfy", null);

        assertFalse(CharacterSwitchHelper.identityMatches(namesake, "Wolfy", "222222222"));
        assertTrue(CharacterSwitchHelper.identityMatches(configured, "Wolfy", "222222222"));
        assertTrue(CharacterSwitchHelper.identityMatches(unreadId, "Wolfy", "222222222"));
        assertTrue(CharacterSwitchHelper.identityMatches(namesake, "Wolfy", null));
    }

    @Test
    void aKnownNamesakesRowIsTriedLast() {
        // Shapes of the roster reads from 22 to 28 Dec 2026, with the names replaced. The namesake
        // is stored the way Chief Profile showed it.
        var namesakes = Set.of(CharacterSwitchHelper.normalizeName("[ABC ]Wolfy"));
        int configured = CharacterSwitchHelper.distanceFromNamesakes("[abc]Wolfy", namesakes);

        for (String read : new String[] {
                "[A BC Wolfy", "[ABC Wolfy", "IA BC Wolfy", "fIA BC Wolfy", "[ABCWolfy", "t [ABC Wolfy"}) {
            assertTrue(CharacterSwitchHelper.distanceFromNamesakes(read, namesakes) < configured, read);
        }
    }

    @Test
    void usableIdentityRequiresConfiguredFieldEvidence() {
        var withId = new CharacterSwitchHelper.LiveCharacter(null, "181743604");
        var withName = new CharacterSwitchHelper.LiveCharacter("Outlaw_1297", null);
        var empty = new CharacterSwitchHelper.LiveCharacter(null, null);

        assertTrue(CharacterSwitchHelper.hasUsableIdentity(withId, "Outlaw_1297", "181743604"));
        assertTrue(CharacterSwitchHelper.hasUsableIdentity(withName, "Outlaw_1297", "181743604"));
        assertFalse(CharacterSwitchHelper.hasUsableIdentity(empty, "Outlaw_1297", "181743604"));
        assertFalse(CharacterSwitchHelper.hasUsableIdentity(
                new CharacterSwitchHelper.LiveCharacter(null, null), "Outlaw_1297", null));
    }

    private static boolean isInside(dev.frostguard.api.domain.AreaData area, PointData point) {
        return point.getX() >= area.topLeft().getX()
                && point.getX() <= area.bottomRight().getX()
                && point.getY() >= area.topLeft().getY()
                && point.getY() <= area.bottomRight().getY();
    }

    @Test
    void namesMatchWhenOcrDropsUnderscoresOrSpacing() {
        assertTrue(CharacterSwitchHelper.namesMatch("Outlaw1297", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("Outlaw_1297", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("Outlaw 1297", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("OUTLAW_1297", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("REXOutlaw_1297", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("[TAG]Outlaw_1297", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("[REX]Ea!l G!ey", "Earl Grey"));
        assertTrue(CharacterSwitchHelper.namesMatch("[REX]Lil Mike", "Lil Mike"));
        assertTrue(CharacterSwitchHelper.namesMatch("jiREXILi Mike _", "Lil Mike"));
        assertTrue(CharacterSwitchHelper.namesMatch("iREXIL Mike _", "Lil Mike"));
        assertTrue(CharacterSwitchHelper.namesMatch("TREX]Lil Mike", "Lil Mike"));
        assertTrue(CharacterSwitchHelper.namesMatch("IREXIEar Grey", "Earl Grey"));
        assertFalse(CharacterSwitchHelper.namesMatch("[Boo]Mik3y", "Lil Mike"));
        assertFalse(CharacterSwitchHelper.namesMatch("[REX]lit M5ke", "Lil Mike"));
        assertEquals("EarlGrey", CharacterSwitchHelper.normalizeName("Ea!l Grey"));
        assertFalse(CharacterSwitchHelper.namesMatch("OtherPlayer", "Outlaw_1297"));
        assertFalse(CharacterSwitchHelper.namesMatch("", "Outlaw_1297"));
        assertEquals("Outlaw1297", CharacterSwitchHelper.normalizeName("Outlaw_1297"));
    }

    @Test
    void namesMatchAcceptsTruncatedOrLightlyMangledRosterOcr() {
        assertTrue(CharacterSwitchHelper.namesMatch("-[REX]Poopybuttt", "Poopybutthole"));
        assertTrue(CharacterSwitchHelper.namesMatch("_[REX]Poopybuttt", "Poopybutthole"));
        assertTrue(CharacterSwitchHelper.namesMatch("[REX]Rick Sanch", "Rick Sanchez"));
        assertTrue(CharacterSwitchHelper.namesMatch("[REX]Outlaw_12", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("[AV7]Outlaw1", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("Y [REX]Outlaw_12", "Outlaw_1297"));
        assertTrue(CharacterSwitchHelper.namesMatch("_[NFG]CheryI", "Cheryl"));
        assertTrue(CharacterSwitchHelper.namesMatch("[REX]Jerry Smit!", "Jerry Smith"));
        assertTrue(CharacterSwitchHelper.namesMatch("[REX]Jerry Smitl", "Jerry Smith"));
        assertTrue(CharacterSwitchHelper.namesMatch("-[REX]Jerry Smitl", "Jerry Smith"));

        assertFalse(CharacterSwitchHelper.namesMatch("[NFG]Woodhous", "Poopybutthole"));
        assertFalse(CharacterSwitchHelper.namesMatch("[W63]Elizabeth", "Poopybutthole"));
        assertFalse(CharacterSwitchHelper.namesMatch("[NFG]Archer", "Rick Sanchez"));
        assertFalse(CharacterSwitchHelper.namesMatch("[REX]Snuffles", "Cheryl"));
        assertFalse(CharacterSwitchHelper.namesMatch("[NFG]Lana Kane", "Jerry Smith"));
        assertFalse(CharacterSwitchHelper.namesMatch("[Boo]Mik3y", "Lil Mike"));
    }

    @Test
    void rosterIdentityUsesServerAndAllianceWhenReadable() {
        assertEquals("REX", CharacterSwitchHelper.parseAllianceTag("[REX]Lil Mike"));
        assertEquals("AV7", CharacterSwitchHelper.parseAllianceTag("[AV7]Outlaw#1254"));
        assertEquals("1160", CharacterSwitchHelper.parseServerNumber("Server #1160"));
        assertEquals("1263", CharacterSwitchHelper.parseServerNumber("server 1263"));
        assertEquals("1160", CharacterSwitchHelper.normalizeServer("Server #1160"));
        assertEquals("REX", CharacterSwitchHelper.normalizeAlliance("[REX]"));

        // Same state + same alliance: name still separates Lil Mike / Earl Grey.
        assertEquals(CharacterSwitchHelper.RosterIdentityDecision.ACCEPT,
                CharacterSwitchHelper.rosterIdentityDecision("1160", "1160", "REX", "REX"));

        // Wrong-state Outlaw is rejected even if the truncated name matched.
        assertEquals(CharacterSwitchHelper.RosterIdentityDecision.REJECT,
                CharacterSwitchHelper.rosterIdentityDecision("1263", "1345", "REX", "AV7"));

        // Wrong alliance on a truncated Outlaw row is rejected.
        assertEquals(CharacterSwitchHelper.RosterIdentityDecision.REJECT,
                CharacterSwitchHelper.rosterIdentityDecision("1263", "1263", "REX", "AV7"));

        // Unreadable server/alliance OCR must not reject a name match.
        assertEquals(CharacterSwitchHelper.RosterIdentityDecision.ACCEPT,
                CharacterSwitchHelper.rosterIdentityDecision("1160", null, "REX", null));
        assertEquals(CharacterSwitchHelper.RosterIdentityDecision.ACCEPT,
                CharacterSwitchHelper.rosterIdentityDecision(null, "1160", null, "REX"));
    }

    @Test
    void discardsIdLabelLeaksFromNameOcr() {
        assertTrue(CharacterSwitchHelper.looksLikeIdLeak("ID 181743604"));
        assertTrue(CharacterSwitchHelper.looksLikeIdLeak("id181743604"));
        assertTrue(CharacterSwitchHelper.looksLikeIdLeak("8641"));
        assertFalse(CharacterSwitchHelper.looksLikeIdLeak("Outlaw_1297"));
        assertFalse(CharacterSwitchHelper.looksLikeIdLeak("[REX]Outlaw_1297"));
        assertFalse(CharacterSwitchHelper.looksLikeIdLeak(""));
    }

    @Test
    void rosterNameBoxStaysOnTheMeasuredNameLine() {
        int furnaceY = 682;
        int top = furnaceY - CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_TOP_OFFSET_Y;
        int bottom = furnaceY - CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_BOTTOM_OFFSET_Y;

        assertEquals(210, CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_X_START);
        assertEquals(400, CommonGameAreas.CHARACTER_NAME_ABOVE_FURNACE_X_END);
        assertEquals(626, top);
        assertEquals(664, bottom);
        assertTrue(bottom - top <= 40);
    }

    @Test
    void nameOcrAllowsUnderscoreAndHyphen() {
        String allowed = CharacterSwitchHelper.nameOcrCfg().getAllowedChars();
        assertTrue(allowed.contains("_"));
        assertTrue(allowed.contains("-"));
        assertTrue(allowed.contains(" "));
        assertEquals(CharacterSwitchHelper.NAME_OCR_ALLOWED_CHARS, allowed);
    }
}

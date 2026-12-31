package dev.frostguard.app.panel.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class BulkProfileTagSelectionTest {

    @Test
    void catalogKeepsTheFirstSpellingOfEachTag() {
        ProfileAux farm = profile(1L, "Farm", "svs");
        ProfileAux main = profile(2L, "SVS", "Main");

        assertEquals(List.of("Farm", "svs", "Main"), BulkProfileTagSelection.catalog(List.of(farm, main)));
    }

    @Test
    void tagMatchIgnoresCaseAndRejectsUntaggedProfiles() {
        ProfileAux farm = profile(1L, "Farm");
        ProfileAux plain = profile(2L);

        assertTrue(BulkProfileTagSelection.hasTag(farm, "farm"));
        assertFalse(BulkProfileTagSelection.hasTag(plain, "Farm"));
        assertFalse(BulkProfileTagSelection.hasTag(farm, " "));
    }

    private static ProfileAux profile(long id, String... tags) {
        ProfileAux profile = new ProfileAux(id, "profile-" + id, "1", true, 50L, "idle", 0L);
        profile.setTags(List.of(tags));
        return profile;
    }
}

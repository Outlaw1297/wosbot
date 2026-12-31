package dev.frostguard.app.panel.profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Tag catalog and membership checks for bulk profile selection. */
final class BulkProfileTagSelection {

    private BulkProfileTagSelection() {
    }

    static List<String> catalog(List<ProfileAux> profiles) {
        Map<String, String> tags = new LinkedHashMap<>();
        if (profiles == null) {
            return List.of();
        }
        for (ProfileAux profile : profiles) {
            if (profile == null) {
                continue;
            }
            for (String tag : profile.getTags()) {
                if (tag == null || tag.isBlank()) {
                    continue;
                }
                tags.putIfAbsent(tag.trim().toLowerCase(Locale.ROOT), tag.trim());
            }
        }
        return new ArrayList<>(tags.values());
    }

    static boolean hasTag(ProfileAux profile, String tag) {
        if (profile == null || tag == null || tag.isBlank()) {
            return false;
        }
        for (String current : profile.getTags()) {
            if (current != null && current.equalsIgnoreCase(tag.trim())) {
                return true;
            }
        }
        return false;
    }
}
